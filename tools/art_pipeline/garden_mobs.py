"""Crimson Garden: a porcelain marionette and a briar in full bloom."""
from math import cos, sin, tau

from PIL import Image, ImageColor, ImageDraw

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, read_json, save_png
from .geo_builder import GeoBuilder, MATERIALS, box_faces
from .lust import INK, PLUM, ROSE, PINK, MARBLE, VELVET, WINE, RUBY, BLUSH, STEEL, PEWTER, PEARL
from .preview_renderer import render, sheet


SIDES = (('left', -1), ('right', 1))
CHINA, VINE, LACE, PETAL, LIGHT, SILK = 'mirror', 'lacquer', 'cloth', 'wax', 'rime', 'bone'
RAMPS = {
    CHINA: (STEEL, PEWTER, '#CBAFBB', MARBLE, '#F5E5DD', PEARL),
    VINE: (INK, '#241525', '#3A2339', STEEL, PEWTER, MARBLE),
    LACE: (INK, VELVET, PLUM, WINE, RUBY, BLUSH),
    PETAL: (PLUM, WINE, RUBY, ROSE, BLUSH, PINK),
    LIGHT: (RUBY, ROSE, ROSE, BLUSH, PINK, PEARL),
    SILK: (PLUM, WINE, ROSE, PINK, MARBLE, PEARL),
}


def dancer():
    g = GeoBuilder('porcelain_dancer', model_space=True, compact=True)
    c = g.cube
    g.bone('root', (0, 12, 0)).bone('corset', (0, 13, 0), 'root')
    c('root', (0, 12.7, .1), (7, 4, 5), VINE)
    c('corset', (0, 16.88, 0), (6, 9, 4), LACE)
    c('corset', (0, 20, 0), (8, 3, 5), VINE)
    c('corset', (0, 18.7, -2.55), (3, 3, 1), CHINA, (0, 0, 45))
    c('corset', (0, 18.7, -3.14), (2, 2, 1), LIGHT, (0, 0, 45))
    c('corset', (0, 21.8, 0), (3, 3, 3), CHINA)
    g.bone('head', (0, 22, 0), 'corset')
    c('head', (0, 25.8, .3), (8, 8, 7), VINE, (0, 1, 0))
    c('head', (0, 25.5, -3.69), (8, 8, 1), CHINA)
    c('head', (0, 29, .55), (9, 2, 7), VINE)
    c('head', (0, 28, 4.3), (5, 5, 4), LACE, (0, 0, 45))
    # A single temple rosette and two hairpins break the symmetry of the mask.
    c('head', (-3.9, 28.7, -2.4), (4, 4, 3), PETAL, (0, 0, 31))
    c('head', (-4.1, 28.8, -4.2), (2, 2, 1), LIGHT, (0, 0, 45))
    for i in range(2):
        c('head', (-5.3-i, 30.4-i, -1-i*.12), (1, 5, 1), LACE, (0, 0, 30+42*i))
    # Short tutu: overlap neighbouring petals at the waist, part them at the hem.
    for i in range(8):
        a = tau*i/8
        c('root', (4.3*sin(a), 12+.3*(i%2), -3.5*cos(a)), (5, 6, 1),
          PETAL if i%2 else LACE, (49, -45*i, 0))
    c('root', (0, 14, 0), (7, 2, 6), CHINA, (0, 3, 0))
    c('root', (0, 14, 3.6), (3, 3, 2), LIGHT, (0, 0, 45))
    for side, s in SIDES:
        leg, shin, arm, wrist, ribbon, thread = (p+'_'+side for p in
                                               ('leg', 'shin', 'arm', 'wrist', 'ribbon', 'thread'))
        g.bone(leg, (s*1.85, 12, 0), 'root')
        c(leg, (s*1.85, 9, 0), (3, 6, 3), CHINA)
        c(leg, (s*1.85, 6.5, 0), (3, 2, 3), VINE, (0, 22, 0))
        g.bone(shin, (s*1.85, 6.5, 0), leg)
        c(shin, (s*1.85, 4, 0), (2, 5, 2), CHINA)
        c(shin, (s*1.85, 1.2, -.4), (2, 2, 3), LACE, (0, -s*8, 0))
        for a in (-32, 32):
            c(shin, (s*1.85, 3, -1.03+.002*a), (1, 3, 1), PETAL, (0, 0, a))
        g.bone(arm, (4*s, 20.4, 0), 'corset')
        c(arm, (s*4.5, 20, 0), (3, 3, 3), CHINA, (0, 0, s*38))
        c(arm, (s*4.5, 17.8, 0), (2, 5, 2), CHINA)
        c(arm, (s*4.5, 15.5, 0), (2, 2, 2), VINE, (0, 45, 0))
        g.bone(wrist, (4.5*s, 15.5, 0), arm)
        c(wrist, (4.5*s, 13.2, 0), (2, 4, 2), CHINA)
        c(wrist, (4.5*s, 12, .12), (3, 2, 3), LACE)
        c(wrist, (4.5*s, 10.5, 0), (2, 2, 2), VINE, (0, 12, 0))
        c(wrist, (4.5*s, 9.92, .12), (5, 1, 1), CHINA)
        c(wrist, (4.5*s, 10, -.8), (2, 2, 1), LIGHT, (0, 0, 45))
        c(wrist, (4.5*s, 6.5, 0), (1, 7, 1), CHINA)
        c(wrist, (4.5*s, 6.7, -.2), (1, 5, 1), LIGHT, (0, 26, 0))
        g.bone(thread, (4.5*s, 20.8, 0), 'corset')
        c(thread, (s*4.5, 26.8, 0), (1, 12, 1), SILK)
        c(thread, (s*4.5, 33, -.12), (2, 2, 1), PETAL, (0, 0, 45))
        c('root', (s*3, 14.6, 3.4), (5, 3, 2), PETAL, (0, 0, 22*s))
        g.bone(ribbon, (s*1.6, 14, 3.6), 'root')
        c(ribbon, (s*1.6, 8, 3.6), (3, 12, 1), LACE)
        c(ribbon, (s*1.6, 2.2, 3.48), (2, 2, 1), PETAL, (0, 0, 45))
    return g


def siren():
    g = GeoBuilder('thorn_siren', model_space=True, compact=True)
    c = g.cube
    g.bone('root', (0, 13, 0)).bone('stem', (0, 14, 0), 'root')
    c('root', (0, 13.2, 0), (8, 4, 6), LACE)
    c('stem', (0, 17, 0), (6, 9, 5), VINE)
    c('stem', (0, 21, 0), (10, 3, 6), LACE)
    c('stem', (0, 18.4, -2.7), (4, 4, 1), PETAL, (0, 0, 45))
    c('stem', (0, 18.4, -3.35), (2, 2, 1), LIGHT, (0, 0, 45))
    g.bone('head', (0, 22, .2), 'stem')
    c('head', (0, 25.4, .39), (7, 8, 6), VINE, (0, 1, 0))
    c('head', (0, 25.2, -3.05), (7, 7, 1), VINE)
    c('head', (0, 28, -3.25), (2, 2, 1), LIGHT, (0, 0, 45))
    c('stem', (0, 24, 4.1), (5, 5, 2), VINE, (0, 0, 45))
    c('stem', (0, 24, 5.2), (3, 3, 1), LIGHT, (0, 0, 45))
    # A corolla surrounds the face, each petal unfolding from a single calyx.
    for i in range(-3, 4):
        name = f'petal_{i+3}'
        g.bone(name, (0, 24, 2.4), 'stem', (0, 0, -i*42))
        c(name, (0, 28, 2.4), (5, 8, 2), PETAL, (15, 0, 0))
        c(name, (0, 31.2, 3.2), (3, 3, 2), PETAL, (15, 0, 45))
    for side, s in SIDES:
        crown, arm, hand, leg = (p+'_'+side for p in ('crown', 'arm', 'hand', 'leg'))
        g.bone(crown, (s*2, 28, -2), 'head')
        c(crown, (s*3.3, 29.35, -2.9+s*.07), (7, 2, 2), VINE, (0, 0, s*19))
        c(crown, (s*6.9, 31.1, -3.06), (2, 5, 2), VINE, (0, 0, -s*19))
        for x, y, angle in ((3.7, 31.2, 11), (8.3, 32.7, 46)):
            c(crown, (s*x, y, -2.9), (1, 4, 1), CHINA, (0, 0, -s*angle))
        c(crown, (s*6, 30, -4), (2, 2, 1), LIGHT, (0, 0, 45))
        c('head', (s*3.7, 25.5, -2.63), (2, 6, 2), LACE, (0, 0, s*15))
        c('stem', (s*3.2, 20, -2.07+s*.06), (3, 7, 2), PETAL, (0, 0, -s*46))
        g.bone(arm, (s*5, 21, 0), 'stem')
        c(arm, (s*5.5, 18.2, 0), (3, 6, 3), VINE)
        c(arm, (s*7.1, 19.4, 0), (1, 5, 1), CHINA, (0, 0, -s*36))
        g.bone(hand, (s*5.5, 15.7, 0), arm)
        c(hand, (s*5.5, 13.5, 0), (2, 6, 2), CHINA)
        c(hand, (s*5.5, 10.6, 0), (3, 3, 3), LIGHT, (0, 45, 0))
        for dx in (-1, 1):
            c(hand, (s*5.5+dx*1.8, 11.2, .08), (1, 5, 3), PETAL, (0, 0, dx*18))
        g.bone(leg, (s*2, 13, 0), 'root')
        c(leg, (s*2.3, 7, 0), (3, 12, 3), VINE)
        c(leg, (s*2.3, 1.3, -.78), (3, 2, 5), VINE, (0, -s*6, 0))
        for dx in (-1, 1):
            c(leg, (s*2.3+dx*1.32, 2.09, -.9+s*.07+dx*.04), (1, 4, 2), PETAL, (0, 0, dx*29))
        for i, z in enumerate((-2.7, .3, 3)):
            name = f'sepal_{side}_{i}'
            g.bone(name, (s*2.5, 14, z), 'root')
            c(name, (s*2.5, 8, z), (4, 12, 1), LACE if i == 1 else PETAL)
    return g


def ease(t, start=0, end=1):
    u = min(1, max(0, (t-start)/(end-start)))
    return u*u*(3-2*u)


def dancer_clips():
    idle = anim.Animation('idle', 2.4)
    walk = anim.Animation('walk', .8)
    charge = anim.Animation('charge', .8, False)
    dash = anim.Animation('dash', .3, False)
    stun = anim.Animation('stun', 2, False)
    for clip, moving in ((idle, 0), (walk, 1)):
        clip.track('corset', 'rotation', lambda t: (-6*moving, 7*sin(tau*t), 3*cos(tau*t)))
        clip.track('head', 'rotation', lambda t: (-4*cos(tau*t), -5*sin(tau*t), -9+4*sin(tau*t)))
        clip.track('root', 'position', lambda t: (0, moving*(.18-.58*cos(tau*t)**2), 0))
        for side, s in SIDES:
            clip.track('leg_'+side, 'rotation', lambda t: (moving*s*26*cos(tau*t), 0, 0))
            clip.track('shin_'+side, 'rotation', lambda t: (-28*moving*max(0, s*sin(tau*t)), 0, 0))
            clip.track('arm_'+side, 'rotation', lambda t: (-s*moving*17*cos(tau*t), 0, s*(42+9*cos(tau*t))))
            clip.track('wrist_'+side, 'rotation', lambda t: (23+8*s*sin(tau*t), 0, -s*18))
            clip.track('ribbon_'+side, 'rotation', lambda t: (-16-24*moving+8*s*sin(tau*t), 0, s*18))
            clip.track('thread_'+side, 'rotation', lambda t: (5*s*sin(tau*t), 0, -s*(21+6*cos(tau*t))))

    # Reach the held pose inside the seven-tick retie. Each six-tick dash ends
    # at the start of charge; it is retriggered by the server, not looped.
    for clip in charge, dash:
        def pull(t):
            return ease(t, 0, .375) if clip is charge else 1-ease(t, .64, 1)

        def strike(t):
            return 0 if clip is charge else ease(t, 0, .24)-ease(t, .54, .94)

        clip.track('root', 'position', lambda t: (0, 1.7*pull(t)+strike(t), -2*strike(t)))
        clip.track('corset', 'rotation', lambda t: (-14*pull(t)-24*strike(t), 24*pull(t)-32*strike(t), 0))
        clip.track('head', 'rotation', lambda t: (11*pull(t)+22*strike(t), -24*pull(t)+32*strike(t), 0))
        for side, s in SIDES:
            clip.track('arm_'+side, 'rotation', lambda t: (-18*pull(t)+144*strike(t), 0,
                                                          s*(42+33*pull(t)-74*strike(t))))
            clip.track('wrist_'+side, 'rotation', lambda t: (23+59*pull(t)-82*strike(t), 0, s*(12*strike(t)-12)))
            clip.track('leg_'+side, 'rotation', lambda t: (s*32*pull(t)-24*strike(t), 0, 0))
            clip.track('shin_'+side, 'rotation', lambda t: (-(26+12*s)*pull(t), 0, 0))
            clip.track('ribbon_'+side, 'rotation', lambda t: (-14-18*pull(t)-52*strike(t), 0, 22*s))
            clip.track('thread_'+side, 'rotation', lambda t: ((24+8*s)*pull(t)+57*strike(t), 0, -s*24))

    # Sever the strings first. The shins fold under as the unstrung corset bows.
    def buckle(t):
        return ease(t, .04, .23)-ease(t, .78, 1)

    def cut(t):
        return ease(t, 0, .085)-ease(t, .9, 1)

    stun.track('root', 'position', lambda t: (0, 2.75*buckle(t)-7.45*buckle(t)**2, 0), steps=40)
    stun.track('corset', 'rotation', lambda t: (-54*buckle(t), 0, 7*buckle(t)))
    stun.track('head', 'rotation', lambda t: (-29*buckle(t), 0, -22*buckle(t)))
    for side, s in SIDES:
        stun.track('leg_'+side, 'rotation', lambda t: (32*buckle(t), 0, s*9*buckle(t)), steps=40)
        stun.track('shin_'+side, 'rotation', lambda t: (-118*buckle(t), 0, 0), steps=40)
        stun.track('arm_'+side, 'rotation', lambda t: (30*buckle(t), 0, s*(42+26*buckle(t))))
        stun.track('wrist_'+side, 'rotation', lambda t: (23+62*buckle(t), 0, -s*18))
        stun.track('thread_'+side, 'scale', lambda t: (1-.99*cut(t),)*3)
        stun.track('ribbon_'+side, 'rotation', lambda t: (-18-39*buckle(t), 0, s*25))
    return idle, walk, charge, dash, stun


def siren_clips():
    idle = anim.Animation('idle', 3)
    walk = anim.Animation('walk', 1.2)
    cast = anim.Animation('cast', 1.2, False)
    interrupt = anim.Animation('interrupt', .8, False)
    for clip in idle, walk, cast, interrupt:
        moving = int(clip is walk)

        def sway(t):
            return sin(tau*t) if clip.loop else 0

        def open_bud(t):
            return ease(t, 0, .77) if clip is cast else 0

        def release(t):
            return ease(t, .78, 1) if clip is cast else 0

        def recoil(t):
            return ease(t, 0, .18)-ease(t, .52, 1) if clip is interrupt else 0

        clip.track('root', 'position', lambda t: (0, moving*(.14+.12*abs(sway(t))), 0))
        clip.track('stem', 'rotation', lambda t: (-7*moving+12*open_bud(t)-31*release(t)+22*recoil(t),
                                                 6*sway(t), -9*recoil(t)))
        clip.track('head', 'rotation', lambda t: (5*sway(t)-12*open_bud(t)+26*release(t), 0, 19*recoil(t)))
        for i in range(-3, 4):
            clip.track(f'petal_{i+3}', 'rotation', lambda t: (5+5*sway(t)+40*open_bud(t)-49*release(t)
                                                              +38*recoil(t), 0, -i*3*open_bud(t)))
        for side, s in SIDES:
            clip.track('leg_'+side, 'rotation', lambda t: (moving*s*20*sway(t), 0, 0))
            clip.track('arm_'+side, 'rotation', lambda t: (-s*15*moving*sway(t)+21*open_bud(t)+52*release(t),
                                                          0, s*(42+61*open_bud(t)-84*release(t)-19*recoil(t))))
            clip.track('hand_'+side, 'rotation', lambda t: (57+s*9*sway(t)+9*open_bud(t)-33*release(t)
                                                           -58*recoil(t), 0, -10*s))
            clip.track('crown_'+side, 'rotation', lambda t: (0, 0, -s*(13*open_bud(t)+24*recoil(t))))
            for i in range(3):
                clip.track(f'sepal_{side}_{i}', 'rotation', lambda t: (18*(1-i)-moving*10+4*s*sway(t),
                                                                     (i-1)*s*30, s*(15+7*i+10*open_bud(t))))
    return idle, walk, cast, interrupt


def bake(files):
    geo, texture, mask = files
    colors = {ImageColor.getrgb(a): ImageColor.getrgb(b) for mat, ramp in RAMPS.items()
              for a, b in zip(MATERIALS[mat], ramp)}
    atlas = Image.open(texture).convert('RGBA')
    atlas.putdata([(*colors[p[:3]], 255) if p[3] else p for p in atlas.getdata()])
    # Work in local Box UV coordinates; never assume the packer's placement.
    for bone in read_json(geo)['minecraft:geometry'][0]['bones']:
        name = bone['name']
        if name == 'head':
            face = bone['cubes'][1]
            x, y, w, h = box_faces(face['size'], face['uv'])['north']
            palette = {'e': INK, 'p': PEARL, 'm': MARBLE, 's': PEWTER, 'r': ROSE, 'h': PINK,
                       'd': STEEL, 'w': WINE, 'v': VELVET}
            # Broken glaze, a hairline fracture and a single blood tear on white china.
            motif = (
                'smpppdms', 'pmppdmms', 'memmmdem', 'erheehre',
                'mrmppmms', 'msmwwmms', 'smmmmmss', 'dssmsssd',
            ) if w == 8 else (
                'dvdedvd', 'vdeeedv', 'reeeeer', 'ehrerhe', 'veereev', 'dvehevd', 'vdvevdv')
            patch = Image.new('RGB', (w, h))
            patch.putdata([ImageColor.getrgb(palette[k]) for row in motif for k in row])
            atlas.paste(patch, (x, y))
        if not name.startswith(('ribbon_', 'sepal_', 'petal_')):
            continue
        panel = bone['cubes'][0]
        for side in ('north', 'south'):
            x, y, w, h = box_faces(panel['size'], panel['uv'])[side]
            patch = Image.new('RGBA', (w, h), PLUM)
            draw = ImageDraw.Draw(patch)
            if name.startswith('ribbon_'):
                draw.line((0, 0, 0, h-1), ROSE)
                draw.line((1, 0, 1, h-1), WINE)
                for k in range(1, h, 4):
                    draw.point((1, k), PINK)
            else:
                draw.rectangle((0, 0, w-2, h-2), WINE)
                draw.line((0, 0, 0, h-2), RUBY)
                draw.line((1, 2, 1, h-2), RUBY)
                draw.line((2, h-3, 2, h-2), BLUSH)
                draw.point((1, h-2), PINK)
                for k in range(1, h-4, 4):
                    draw.line((1, k+2, 3, k), ROSE)
                if name.startswith('petal_'):
                    patch = patch.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
            if ('left' in name) != (side == 'south'):
                patch = patch.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            atlas.paste(patch, (x, y))
    bright = {ImageColor.getrgb(color) for color in (PINK, ROSE, BLUSH)}
    glow = Image.new('RGBA', atlas.size)
    glow.putdata([p if p[:3] in bright else (0, 0, 0, 0) for p in atlas.getdata()])
    save_png(atlas, texture)
    save_png(glow, mask)


def build():
    textures = []
    for model, clips in ((dancer(), dancer_clips()), (siren(), siren_clips())):
        files = model.export(ASSETS, seed=621)
        bake(files)
        textures.extend(files[1:])
        path = anim.export(ASSETS, model, *clips)
        for clip in clips:
            phase = {'charge': 1, 'dash': .5, 'stun': .4, 'cast': .75, 'interrupt': .3}.get(clip.name, .125)
            render(*files, PREVIEWS/f'garden_{model.name}_{clip.name}.png', path,
                   f'animation.{model.name}.{clip.name}', clip.duration*phase, cell=320)
    sheet(textures, PREVIEWS/'garden_mob_atlas.png', 2)
