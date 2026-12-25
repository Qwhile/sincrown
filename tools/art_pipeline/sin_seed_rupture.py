"""Four articulated shell valves around an empty host channel, in model pixels."""
from math import sin, tau
from PIL import Image

from . import anim_builder, preview_renderer
from .common import ASSETS, PREVIEWS, save_png, read_json, write_json
from .geo_builder import GeoBuilder

NAME = 'sin_seed_rupture'
VALVES = [(f'claw_{side}_{face}', x, z) for side, x in [('l', -1), ('r', 1)]
          for face, z in [('front', -1), ('back', 1)]]


def shell():
    m = GeoBuilder(NAME, model_space=True, compact=True)
    m.bone('core', (0, 12, 0))
    for z in (-1, 1):
        m.cube('core', (0, 12, z*10), (5, 5, 2), 'amethyst', (0, 0, 45))
        m.cube('core', (0, 12, z*11.4), (3, 3, 1), 'rime', (0, 0, 45))
        m.cube('core', (0, 12, z*12.1), (1, 8, 1), 'rime')
        for side in (-1, 1):
            m.cube('core', (side*2.4, 12, z*11.7), (1, 4, 1), 'emerald', (0, 0, side*22))
    for bone, x, z in VALVES:
        m.bone(bone, (x*8, 12, z*4))
        def part(px, py, pz, size, mat, roll=0, yaw=0):
            m.cube(bone, (x*px, py, z*pz), size, mat, (0, x*z*yaw, x*roll))
        part(9, 12, 4, (3, 8, 7), 'obsidian', 0, -9)
        part(7.4, 12, 8.1, (4, 10, 3), 'obsidian', 0, -32)
        part(6, 12, 9.8, (2, 7, 2), 'amethyst', 0, -26)
        part(5.1, 12, 10.6, (1, 5, 1), 'rime')
        part(10.8, 14.5, 4, (2, 9, 3), 'obsidian', -22)
        part(12.3, 20, 4, (1, 5, 2), 'mirror', 13)
        part(11.1, 23, 4, (1, 3, 1), 'mirror', 39)
        part(10.95, 12, 4, (1, 5, 1), 'amethyst', -16, 0)
        part(10.95, 14, 5.3, (1, 1, 4), 'rime', 0, -12)
        part(11.05, 10, 3.2, (1, 1, 3), 'emerald', 0, 15)
        for s in (-1, 1):
            part(6.1, 12+s*5.3, 8.8, (3, 6, 3), 'obsidian', s*32)
            part(6.2, 12+s*5.3, 10.4, (1, 5, 1), 'mirror', s*32)
            part(3.8, 12+s*7.6, 9.3, (2, 4, 2), 'mirror', s*75)
            part(1.85, 12+s*7, 9.5, (1, 3, 1), 'rime', -s*34)
            part(8.6, 12+s*6, 7.2, (2, 6, 2), 'amethyst', -s*21)
            part(9.35, 12+s*10, 7.2, (1, 4, 1), 'mirror', s*13)
    return m


def motion(prime):
    clip = anim_builder.Animation('prime_rupture' if prime else 'rupture', 1.8 if prime else 1.4, False)
    def ramp(t, a, b):
        u = min(1, max(0, (t-a)/(b-a)))
        return u*u*(3-2*u)
    def pulse(t): return sin(tau*t*(5 if prime else 3))**2
    def tear(t): return ramp(t, .55, .73) * (1.45 if prime else 1)
    def fade(t): return 1-.99*ramp(t, .76, 1)
    def core(t): return (.74 + pulse(t)*.2 + .49*tear(t)) * (1-.99*ramp(t, .8, .98))
    clip.track('core', 'scale', lambda t: (core(t), core(t), 1-.99*ramp(t, .8, .98)), 36)
    for bone, x, z in VALVES:
        def spread(t):
            opening = 1.8*(1-ramp(t, 0, .55)) + .42*pulse(t) + 8*tear(t) + 6*ramp(t,.72,1)
            return (x*opening, x*z*tear(t)*6, z*opening*.55)
        clip.track(bone, 'position', spread, 36)
        clip.track(bone, 'rotation', lambda t: (z*tear(t)*9, x*z*tear(t)*24, -x*tear(t)*18), 36)
        clip.track(bone, 'scale', lambda t: (fade(t),)*3)
    return clip


def build(assets=ASSETS):
    model = shell()
    files = model.export(assets, seed=149)
    clips = [motion(False), motion(True)]
    animations = anim_builder.export(assets, model, *clips)
    preview_renderer.render(*files, PREVIEWS/f'{NAME}.png')
    for clip in clips:
        sheet = Image.new('RGB', (4*244, 2*244), '#44525B')
        for i, phase in enumerate((.05, .52, .72, .87)):
            path = PREVIEWS/f'{NAME}_{clip.name}.png'
            frame = preview_renderer.render(*files, path, animations, f'animation.{NAME}.{clip.name}',
                                            clip.duration*phase, cell=242)
            sheet.paste(frame.crop((0, 0, 242, 242)), (244*i, 0))
            sheet.paste(frame.crop((245, 245, 487, 487)), (244*i, 244))
        save_png(sheet, path)
    for locale, name, alert, invalid in (
        ('zh_cn', '罪种撕裂', '原罪破壳，%s 枚罪种被强行唤醒！', '目标不可寄生、正在蜕变或没有休眠罪种。'),
        ('en_us', 'Sin Seed Rupture', 'Prime Sin erupts! Seeds awakened: %s', 'Invalid host, transformation in progress or no dormant seed.')):
        path = assets/'lang'/f'{locale}.json'
        table = read_json(path)
        table.update({'entity.sincrown.sin_seed_rupture': name, 'message.sincrown.sin_seed_prime': alert,
                      'message.sincrown.sin_seed_invalid': invalid})
        write_json(path, table)
