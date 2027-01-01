from math import sin, tau
from PIL import Image, ImageDraw, ImageChops
from .common import ASSETS, PREVIEWS, ROOT, save_png, write_json
from .geo_builder import GeoBuilder
from .anim_builder import Animation, export
from .preview_renderer import render


def build():
    name = 'training_dummy'
    model = GeoBuilder(name, compact=True)
    model.bone('base', (0, 0, 0)).bone('post', (0, 4, 0), 'base')
    model.cube('base', (0, 1, 0), (13, 2, 10), 'antique')
    model.cube('base', (0, 3, 0), (7, 2, 7), 'obsidian')
    model.cube('post', (0, 13, 0), (4, 19, 4), 'antique')
    model.cube('post', (0, 16, 0), (10, 11, 6), 'antique')
    model.cube('post', (0, 11, 0), (11, 2, 7), 'obsidian')
    model.cube('post', (0, 26.5, 0), (8, 8, 8), 'antique')
    model.cube('post', (0, 29, 0), (9, 1, 9), 'obsidian')
    for sign in (-1, 1):
        model.cube('post', (2*sign, 26.5, -4.1), (1, 2, 1), 'rime')
        model.cube('post', (9*sign, 19, 0), (8, 4, 4), 'antique')
        for x in (6, 12):
            model.cube('post', (x*sign, 19, 0), (2, 5, 5), 'obsidian')
    for i, mat in enumerate(('obsidian', 'rime', 'lacquer', 'rime')):
        side = 8-2*i
        model.cube('post', (0, 16.5, -3.5-.35*i), (side, side, 1), mat)
    files = model.export(ASSETS)
    anim = export(ASSETS, model, Animation('hit', .4, False).track(
        'post', 'rotation', lambda t: (10*sin(tau*t)*(1-t)**2, 0, 0), 8))
    render(*files, PREVIEWS / 'training_dummy.png', anim, 'animation.training_dummy.hit', .08, cell=245)

    image = Image.open(ROOT / 'tools/reference/training_dummy.png').convert('RGBA')
    red, green, blue, _ = image.split()
    image.putalpha(ImageChops.subtract(ImageChops.darker(red, blue), green).point(lambda v: 0 if v > 80 else 255))
    icon = image.resize((16, 16), Image.Resampling.BOX)
    icon.putalpha(icon.getchannel('A').point(lambda a: 255 if a > 100 else 0))
    draw = ImageDraw.Draw(icon)
    draw.line((6, 2, 9, 2), '#1A2228')
    draw.line((6, 3, 9, 3), '#734329')
    for x in (6, 9):
        draw.point((x, 3), '#B8FFF0')
    for x in (1, 5, 10, 14):
        draw.line((x, 6, x, 7), '#1A2228')
        draw.point((x, 6), '#44525B')
    draw.rectangle((6, 6, 9, 9), '#2AD69F')
    draw.rectangle((7, 7, 8, 8), '#0F5C42')
    draw.point((7, 6), '#B8FFF0')
    draw.line((6, 10, 9, 10), '#1A2228')
    draw.line((6, 13, 9, 13), '#44525B')
    draw.line((5, 14, 10, 14), '#AD7641')
    save_png(icon, ASSETS / 'textures/item/training_dummy.png')
    save_png(icon.resize((192, 192), Image.Resampling.NEAREST), PREVIEWS / 'training_dummy_item.png')
    write_json(ASSETS / 'models/item/training_dummy.json', {'parent': 'minecraft:item/generated',
               'textures': {'layer0': 'sincrown:item/training_dummy'}})


if __name__ == '__main__':
    build()
