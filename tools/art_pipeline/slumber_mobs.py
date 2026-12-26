"""A spring-driven sentry and a floating weaver wrapped in a star chart."""
from math import cos, sin, pi, tau, hypot

from PIL import Image, ImageColor, ImageDraw

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, read_json, save_png
from .geo_builder import GeoBuilder, MATERIALS, box_faces
from .preview_renderer import render, sheet
from .slumber_art import VOID, SLATE, SILVER, NIGHT, ICE, BLUE, DREAM, star


# Reuse the builder's bevels, highlights and distinct cloth/metal shading patterns.
ARMOR, METAL, SILK, LIGHT, GEM, DARK = 'obsidian', 'mirror', 'cloth', 'rime', 'ruby', 'lacquer'
RAMPS = {
    ARMOR: (VOID, SLATE, NIGHT, NIGHT, SILVER, ICE),
    METAL: (VOID, SLATE, NIGHT, SILVER, SILVER, ICE),
    SILK: (VOID, SLATE, NIGHT, NIGHT, NIGHT, SILVER),
    LIGHT: (NIGHT, BLUE, BLUE, BLUE, BLUE, BLUE),
    GEM: (NIGHT, DREAM, DREAM, DREAM, DREAM, DREAM),
    DARK: (VOID, VOID, VOID, SLATE, NIGHT, SILVER),
}
SIDES = (('left', -1), ('right', 1))


def keeper():
    g = GeoBuilder('clockwork_dreamkeeper', model_space=True, compact=True)
    c = g.cube
    g.bone('root', (0, 0, 0)).bone('chest', (0, 12, 0), 'root')
    c('root', (0, 12, 0), (10, 4, 7), DARK)
    c('chest', (0, 19, 0), (12, 14, 8), ARMOR)
    c('chest', (0, 23, 0), (16, 7, 9), DARK)
    c('chest', (0, 26, 0), (13, 3, 8), METAL)
    g.bone('dial', (0, 19, -5), 'chest')
    c('dial', (0, 19, -4.9), (11, 11, 1), DARK)
    for i in range(12):
        a = i*tau/12
        c('dial', (6*sin(a), 19+6*cos(a), -4.5), (2, 2, 2), METAL, (0, 0, -30*i))
    g.bone('hand', (0, 19, -6), 'dial')
    c('hand', (0, 20.5, -5.93), (1, 5, 1), LIGHT)
    c('dial', (0, 19, -6.55), (2, 2, 1), GEM, (0, 0, 45))
    # The bow of the key has two open loops, turning on the same spindle as the dial.
    g.bone('key', (0, 20, 7), 'chest')
    c('key', (0, 20, 6), (5, 5, 5), METAL, (0, 0, 45))
    c('key', (0, 20, 9), (2, 7, 2), METAL)
    c('key', (0, 20, 10.2), (2, 2, 1), GEM, (0, 0, 45))
    g.bone('head', (0, 26, -1), 'chest')
    c('head', (0, 29.4, -2), (8, 8, 7), ARMOR)
    c('head', (0, 29, -5.7), (8, 4, 2), DARK)
    c('head', (0, 31, -5.9), (9, 2, 2), METAL)
    c('head', (0, 29, -7), (1, 5, 1), METAL)
    c('head', (0, 33.5, -1), (2, 3, 7), METAL, (9, 0, 0))
    for side, s in SIDES:
        c('key', (6*s, 20, 9), (2, 6, 2), METAL)
        for dy in (-3, 3):
            c('key', (3*s, 20+dy, 9.12), (6, 2, 2), METAL)
        c('head', (2*s, 29.2, -6.58), (3, 1, 1), LIGHT, (0, 0, s*9))
        c('head', (4*s, 29, -2), (2, 5, 5), METAL)
        c('head', (4.7*s, 32, -1), (1, 7, 3), ARMOR, (28, 0, -s*12))
        leg, arm, fore = (part+'_'+side for part in ('leg', 'arm', 'fore'))
        g.bone(leg, (3*s, 12, 0), 'root')
        c(leg, (3.4*s, 8, 0), (5, 10, 5), DARK)
        c(leg, (3.7*s, 4.5, 0), (6, 7, 6), ARMOR)
        c(leg, (3.7*s, 2, -1), (6, 4, 9), METAL)
        c(leg, (3.7*s, 7.6, -3), (4, 4, 2), METAL, (0, 0, 45))
        c(leg, (3.7*s, 7.6, -4), (2, 2, 1), GEM, (0, 0, 45))
        g.bone(arm, (8*s, 24, 0), 'chest')
        c(arm, (9.5*s, 21, 0), (5, 9, 5), DARK, (0, 0, 12*s))
        c(arm, (10*s, 24.7, 0), (7, 6, 8), ARMOR, (0, 0, -s*16))
        c(arm, (10*s, 24.7, -4), (6, 2, 2), METAL, (0, 0, -s*16))
        c(arm, (10*s, 24.7, -5), (2, 2, 1), LIGHT, (0, 0, 45))
        g.bone(fore, (10.5*s, 18, 0), arm)
        c(fore, (11*s, 15, -2.6), (6, 9, 6), ARMOR, (41, 0, 0))
        c(fore, (11*s, 13.5, -4), (7, 3, 7), METAL, (41, 0, 0))
        c(fore, (11*s, 12, -6), (5, 5, 5), DARK)
    g.bone('axe', (11, 12, -6), 'fore_right', (-19, 0, -9))
    c('axe', (11, 18, -6), (2, 24, 2), METAL)
    c('axe', (11, 6, -6), (3, 3, 3), GEM, (0, 0, 45))
    c('axe', (11, 27, -6), (5, 5, 4), ARMOR, (0, 0, 45))
    c('axe', (11, 27, -8.3), (3, 3, 1), LIGHT, (0, 0, 45))
    c('axe', (15, 27, -6.13), (7, 6, 3), ARMOR)
    c('axe', (18, 27, -6), (3, 9, 3), METAL)
    c('axe', (19.5, 27, -6), (1, 9, 2), LIGHT)
    for s in (-1, 1):
        c('axe', (17, 27+5*s, -5.9), (3, 5, 3), METAL, (0, 0, 34*s))
        c('axe', (18.2, 27+5*s, -6.08), (1, 5, 2), LIGHT, (0, 0, 34*s))
    return g


def weaver():
    g = GeoBuilder('veil_dreamweaver', model_space=True, compact=True)
    c = g.cube
    g.bone('root', (0, 0, 0)).bone('mantle', (0, 19, 0), 'root')
    c('mantle', (0, 19, 0), (7, 11, 5), DARK)
    c('mantle', (0, 23, 0), (12, 4, 6), SILK)
    c('mantle', (0, 17, 0), (8, 2, 6), METAL)
    c('mantle', (0, 21, -3.3), (4, 4, 2), METAL, (0, 0, 45))
    c('mantle', (0, 21, -4.4), (3, 3, 1), GEM, (0, 0, 45))
    g.bone('head', (0, 24, 0), 'mantle')
    c('head', (0, 27.5, .4), (9, 8, 8), SILK)
    c('head', (0, 28, -3.7), (7, 7, 2), DARK)
    c('head', (0, 32, 1), (6, 4, 6), SILK, (20, 0, 0))
    c('head', (0, 31, -5), (2, 2, 1), GEM, (0, 0, 45))
    g.bone('halo', (0, 29, 3), 'head')
    # Open crescent behind the hood, with suspended star tips.
    for i in range(-5, 6):
        a = i*pi/8
        c('halo', (8*sin(a), 29-8*cos(a), 3+.04*(i%2)), (4, 2, 2), METAL, (0, 0, i*22.5))
    for side, s in SIDES:
        c('halo', (6*s, 34, 3), (2, 5, 2), LIGHT, (0, 0, s*38))
        c('head', (1.8*s, 28, -4.6), (2, 1, 1), LIGHT, (0, 0, -s*18))
        c('head', (2.6*s, 30.4, -4.7), (6, 1, 1), METAL, (0, 0, s*18))
        c('head', (4.2*s, 26, -3.6), (2, 9, 3), SILK, (0, 0, s*10))
        c('head', (5*s, 21.8, -3.6), (2, 2, 2), GEM, (0, 0, 45))
        arm, sleeve = 'arm_'+side, 'sleeve_'+side
        g.bone(arm, (5*s, 23, 0), 'mantle')
        c(arm, (7*s, 21, 0), (4, 8, 4), SILK, (0, 0, s*44))
        c(arm, (9*s, 18.7, -2), (3, 6, 3), METAL, (64, 0, 0))
        c(arm, (9*s, 17.6, -5), (3, 3, 3), GEM, (0, 0, 45))
        for dx in (-1, 1):
            c(arm, (9*s+dx, 18.2, -6.5), (1, 1, 3), METAL, (20, dx*12, 0))
        g.bone(sleeve, (8*s, 20, 0), arm)
        c(sleeve, (10*s, 13, 0), (5, 16, 1), SILK, (-12, 0, 15*s))
        c(sleeve, (12*s, 5.5, 1.6), (2, 2, 2), LIGHT, (0, 0, 45))
        for name, x, y, z, h, angle in (('veil', 2.4, 11, -2, 14, 4), ('train', 5, 14, 4, 22, 20)):
            bone = name+'_'+side
            g.bone(bone, (s*(x-1), y+h/2, z), 'mantle')
            c(bone, (s*x, y, z), (6, h, 1), SILK, (-8, 0, s*angle))
            c(bone, (s*(x+h*.5*sin(angle*pi/180)), y-h*.5*cos(angle*pi/180), z+h*.07), (2, 3, 2), GEM, (0, 0, 45))
    return g


def ease(t, start=0, end=1):
    u = max(0, min(1, (t-start)/(end-start)))
    return u*u*(3-2*u)


def keeper_clips():
    idle = anim.Animation('idle', 3.2)
    idle.track('chest', 'position', anim.breathe(.55))
    idle.track('head', 'rotation', lambda t: (-28-5*cos(tau*t), 0, 4*sin(tau*t)))
    idle.track('hand', 'rotation', lambda t: (0, 0, 9*sin(tau*t)))
    idle.track('key', 'rotation', lambda t: (0, 0, -5*sin(tau*t)))
    walk = anim.Animation('walk', 1.2)
    walk.track('chest', 'position', lambda t: (0, .7*sin(tau*t)**2, 0))
    walk.track('head', 'rotation', lambda t: (-6+3*sin(2*tau*t), 6*cos(tau*t), 0))
    walk.track('hand', 'rotation', lambda t: (0, 0, -360*t))
    walk.track('key', 'rotation', lambda t: (0, 0, 360*t))
    for side, s in SIDES:
        walk.track('leg_'+side, 'position', lambda t: (0, 2.5*max(0, s*sin(tau*t)), s*3*cos(tau*t)))
        walk.track('arm_'+side, 'rotation', lambda t: (s*10*cos(tau*t), 0, 0))
    wind = anim.Animation('windup', 1.2, False)
    slam = anim.Animation('slam', .8, False)
    # The end of the ratcheting lift is also frame zero of the chop.
    for clip in wind, slam:
        def lift(t):
            return ease(t, 0, .88) if clip is wind else 1-ease(t, 0, .3)

        def hit(t):
            return 0 if clip is wind else ease(t, 0, .3)-ease(t, .44, 1)

        def spring(t):
            return (360*t-9*sin(4*tau*t)) if clip is wind else 360*lift(t)

        clip.track('chest', 'rotation', lambda t: (9*lift(t)-14*hit(t), -12*lift(t)+10*hit(t), 0))
        clip.track('head', 'rotation', lambda t: (-8*lift(t)+6*hit(t), 10*lift(t), 0))
        clip.track('arm_right', 'rotation', lambda t: (85*lift(t)+44*hit(t), 0, 0))
        clip.track('fore_right', 'rotation', lambda t: (8*lift(t), 0, 0))
        clip.track('arm_left', 'rotation', lambda t: (42*lift(t)-20*hit(t), 0, -18*hit(t)))
        clip.track('axe', 'rotation', lambda t: (-32*lift(t)-142.25*hit(t), 0, 9*hit(t)))
        clip.track('key', 'rotation', lambda t: (0, 0, spring(t)))
        clip.track('hand', 'rotation', lambda t: (0, 0, -spring(t)))
    weak = anim.Animation('stagger', 1.5, False)

    def recoil(t):
        return ease(t, 0, .12)-ease(t, .62, 1)

    weak.track('chest', 'rotation', lambda t: (14*recoil(t), 0, 6*sin(4*tau*t)*recoil(t)))
    weak.track('head', 'rotation', lambda t: (-40*recoil(t), 12*sin(3*tau*t)*recoil(t), 0))
    weak.track('arm_right', 'rotation', lambda t: (-20*recoil(t), 0, 27*recoil(t)))
    weak.track('axe', 'rotation', lambda t: (-43*recoil(t), 0, -28*recoil(t)))
    weak.track('key', 'rotation', lambda t: (0, 0, -360*ease(t, 0, .45)))
    weak.track('hand', 'rotation', lambda t: (0, 0, 360*ease(t, 0, .45)+24*recoil(t)*sin(5*tau*t)))
    death = anim.Animation('death', 1, False)
    death.track('chest', 'rotation', lambda t: (-46*ease(t, .12, .82), 0, 0))
    death.track('head', 'rotation', lambda t: (-30*ease(t, 0, .65), 0, 0))
    death.track('key', 'rotation', lambda t: (0, 0, -480*ease(t)))
    death.track('hand', 'rotation', lambda t: (0, 0, 510*ease(t)))
    death.track('axe', 'rotation', lambda t: (-29*ease(t), 0, -44*ease(t)))
    for side, s in SIDES:
        death.track('arm_'+side, 'rotation', lambda t: (31*ease(t), 0, 12*s*ease(t)))
    return idle, walk, wind, slam, weak, death


def weaver_clips():
    idle = anim.Animation('idle', 3)
    walk = anim.Animation('walk', 1.8)
    cast = anim.Animation('cast', 1.2, False)
    death = anim.Animation('death', 1, False)
    for clip, tilt, bob in ((idle, 0, 1.8), (walk, -12, 2.6)):
        clip.track('mantle', 'position', anim.breathe(bob))
        clip.track('mantle', 'rotation', lambda t: (tilt, 0, 3*sin(tau*t)))
        clip.track('head', 'rotation', lambda t: (-tilt-4*cos(tau*t), 7*sin(tau*t), 0))
        clip.track('halo', 'rotation', lambda t: (0, 0, 6*sin(tau*t)))
        for side, s in SIDES:
            clip.track('arm_'+side, 'rotation', lambda t: (6*sin(tau*t), 0, s*(8-5*cos(tau*t))))
            for i, part in enumerate(('train', 'veil', 'sleeve')):
                clip.track(part+'_'+side, 'rotation', lambda t: (tilt+6*sin(tau*t-i), 0, s*5*cos(tau*t-i)))

    def gather(t):
        return ease(t, 0, .5)-ease(t, .65, 1)

    cast.track('mantle', 'position', lambda t: (0, 3*gather(t), -2*gather(t)))
    cast.track('halo', 'scale', lambda t: (1+.25*gather(t), 1+.25*gather(t), 1))
    cast.track('head', 'rotation', lambda t: (10*sin(tau*t), 0, 0))
    death.track('mantle', 'position', lambda t: (0, 4*sin(pi*t), 0))
    death.track('mantle', 'rotation', lambda t: (0, 145*ease(t), 0))
    death.track('mantle', 'scale', lambda t: (1-.94*ease(t), 1-.92*ease(t, .35, 1), 1-.94*ease(t)))
    death.track('halo', 'rotation', lambda t: (0, 0, 155*ease(t)))
    for side, s in SIDES:
        cast.track('arm_'+side, 'rotation', lambda t: (46*gather(t), 47*s*gather(t), 0))
        cast.track('sleeve_'+side, 'rotation', lambda t: (-48*gather(t), 0, 20*s*gather(t)))
        for part in ('train', 'veil'):
            cast.track(part+'_'+side, 'rotation', lambda t: (-16*gather(t), 0, 19*s*gather(t)))
        death.track('arm_'+side, 'rotation', lambda t: (0, 0, s*74*ease(t)))
        death.track('train_'+side, 'rotation', lambda t: (0, 0, s*48*ease(t)))
    return idle, walk, cast, death


def bake(files):
    geo, texture, mask = files
    # Re-map existing materials locally; the shared material table stays untouched.
    colors = {ImageColor.getrgb(src): ImageColor.getrgb(dst) for mat, ramp in RAMPS.items()
              for src, dst in zip(MATERIALS[mat], ramp)}
    atlas = Image.open(texture).convert('RGBA')
    atlas.putdata([(*colors[p[:3]], 255) if p[3] else p for p in atlas.getdata()])
    for bone in read_json(geo)['minecraft:geometry'][0]['bones']:
        name = bone['name']
        if name == 'axe':
            shaft = bone['cubes'][0]
            for x, y, w, h in box_faces(shaft['size'], shaft['uv']).values():
                if h > 1:
                    for i in range(h):
                        atlas.putpixel((x, y+i), ImageColor.getrgb((SILVER, NIGHT, SILVER, ICE)[i%4]))
        if name != 'dial' and not name.startswith(('train_', 'veil_', 'sleeve_')):
            continue
        panel = bone['cubes'][0]
        faces = box_faces(panel['size'], panel['uv'])
        for side in ('north', 'south'):
            x, y, w, h = faces[side]
            patch = Image.new('RGBA', (w, h), VOID)
            d = ImageDraw.Draw(patch)
            if name == 'dial':
                d.ellipse((0, 0, 10, 10), NIGHT, SILVER)
                d.arc((0, 0, 10, 10), 175, 290, ICE)
                d.ellipse((2, 2, 8, 8), VOID)
                for i in range(12):
                    a = i*tau/12
                    d.point((5+round(4*sin(a)), 5+round(4*cos(a))), BLUE if i%3 == 0 else SILVER)
                d.line((5, 5, 7, 4), BLUE)
            else:
                # Moonlit selvage and a constellation running down the folds.
                d.rectangle((1, 0, w-2, h-2), NIGHT)
                d.line((0, 0, 0, h-3), SILVER)
                d.line((w-2, 0, w-2, h-3), SLATE)
                for i in range(2, h-2, 4):
                    d.point((1 if i%8 == 2 else w-2, i), DREAM)
                star(d, w//2, h//2, BLUE)
                d.line([(0, h-4), (w//2, h-2), (w-1, h-4)], DREAM)
                if name.endswith('left') != (side == 'south'):
                    patch = patch.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            atlas.paste(patch, (x, y))
    luminous = {ImageColor.getrgb(c) for c in (BLUE, DREAM)}
    glow = Image.new('RGBA', atlas.size)
    glow.putdata([p if p[:3] in luminous else (0, 0, 0, 0) for p in atlas.getdata()])
    save_png(atlas, texture)
    save_png(glow, mask)


def bubble():
    image = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            r = hypot(x-7.5, y-7.5)
            if r < 7.6:
                if r > 6.6:
                    color, alpha = (BLUE, 222) if x+y < 14 else (NIGHT, 205)
                elif r > 5.5:
                    color, alpha = (ICE, 187) if x+y < 12 else (DREAM, 176)
                else:
                    color, alpha = (NIGHT if y < 9 else BLUE), int(30+12*r)
                image.putpixel((x, y), (*ImageColor.getrgb(color), alpha))
    d = ImageDraw.Draw(image)
    d.line((3, 5, 5, 3), ICE)
    d.point((6, 3), ICE)
    d.arc((2, 2, 13, 13), 30, 75, BLUE)
    star(d, 8, 8, DREAM)
    d.point((11, 6), ICE)
    path = ASSETS/'textures/entity/dream_bubble.png'
    save_png(image, path)
    return path


def build():
    textures = []
    for g, actions, limit in ((keeper(), keeper_clips(), 5), (weaver(), weaver_clips(), 2)):
        files = g.export(ASSETS, seed=922, shell_limit=limit)
        bake(files)
        textures.extend(files[1:])
        path = anim.export(ASSETS, g, *actions)
        for action in actions:
            phase = {'windup': .9, 'slam': .35, 'death': .7}.get(action.name, .25 if action.loop else .5)
            render(*files, PREVIEWS/f'slumber_{g.name}_{action.name}.png', path,
                   f'animation.{g.name}.{action.name}', action.duration*phase, cell=320)
    sheet(textures, PREVIEWS/'slumber_mob_atlas.png', 2)
    sheet([bubble()], PREVIEWS/'slumber_dream_bubble.png', 1)
