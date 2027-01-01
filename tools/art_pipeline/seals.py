"""Seven carved silhouettes and a brass-bound folio, painted on a 32 px grid."""
from PIL import ImageColor, Image, ImageDraw, ImageFilter

from .altar import GOLD, SUN, BRONZE
from .common import ASSETS, PREVIEWS, save_png, write_json
from .pixel_art import DEEP, JADE, MINT, VOID, SHADE, SLATE, SILVER, gem, outline
from .preview_renderer import sheet

SINS = ("gluttony", "sloth", "greed", "lust", "envy", "wrath", "pride")
TONES = {
    'gluttony': ('#51250C', '#E88530', '#FFDE99'),
    'sloth': ('#1E3A5F', '#6EC6FF', '#D6E4F0'),
    'greed': ('#58400A', '#EDBF38', '#FFF6B0'),
    'lust': ('#591735', '#EF528A', '#FFCCD9'),
    'envy': (DEEP, JADE, MINT),
    'wrath': ('#61131A', '#E34238', '#FFC7B2'),
    'pride': ('#381654', '#A071E4', '#F2D6FF'),
}
LOW, MED, EDGE, FLASH = "#2B3543", "#566170", "#8793A0", "#B8B8AD"


def eye(d):
    for s in (-1, 1):
        x = lambda t: 15 + s*t + int(s > 0)
        d.polygon([(x(0), 9), (x(6), 9), (x(13), 5), (x(10), 11), (x(14), 14),
                   (x(9), 18), (x(11), 23), (x(6), 20), (x(1), 24)], DEEP)
        d.line([(x(0), 10), (x(5), 10), (x(13), 6)], JADE, 2)
        d.line([(x(0), 10), (x(5), 10), (x(13), 6)], MINT)
        d.polygon([(x(0), 10), (x(7), 12), (x(13), 15), (x(6), 20), (x(0), 22)], VOID)
        d.line([(x(0), 10), (x(7), 12), (x(13), 15)], MINT, 2)
        d.line([(x(0), 22), (x(7), 19), (x(13), 15)], JADE)
    d.ellipse((10, 10, 21, 21), JADE, MINT)
    d.polygon([(15, 10), (18, 15), (16, 21), (13, 16)], VOID)
    d.point((13, 12), "#FFFFFF")
    d.line([(20, 4), (17, 9), (20, 10), (17, 14)], VOID, 2)
    d.line([(11, 19), (14, 22), (11, 25)], VOID, 2)
    for x, y, r in ((16, 4, 2), (8, 24, 2), (15, 26, 3), (23, 23, 1), (4, 12, 1)):
        gem(d, x, y, r)


def badge(name):
    im = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(im)
    if name == "envy":
        eye(d)
        glow = Image.new("RGBA", im.size, JADE)
        glow.putalpha(im.getchannel("A").filter(ImageFilter.GaussianBlur(2.2)).point(lambda a: a*.66))
        glow.alpha_composite(outline(im))
        return glow
    if name == "gluttony":
        d.polygon([(2, 8), (9, 10), (14, 5), (19, 7), (23, 10), (29, 6), (27, 19),
                   (21, 26), (16, 28), (8, 24), (4, 17)], MED, EDGE)
        d.polygon([(4, 11), (12, 9), (20, 10), (28, 9), (24, 19), (16, 25), (8, 20)], VOID)
        for x, y in ((5, 10), (10, 10), (15, 9), (20, 10), (25, 10)):
            d.polygon([(x-2, y), (x+2, y), (x, y+(8 if x in (5, 25) else 5))], EDGE)
            d.line((x-2, y, x, y+3), FLASH)
        for x in (9, 13, 17, 21):
            y = 24 - abs(x-15)//2
            d.polygon([(x-1, y), (x+2, y), (x+1, y-4)], EDGE)
        d.line([(9, 6), (14, 3), (20, 5)], MED)
        palette = {MED: '#E88530', EDGE: '#FFDE99', FLASH: '#FFF0B5', VOID: '#1A110B'}
        amber = {ImageColor.getcolor(k, 'RGBA'): ImageColor.getcolor(v, 'RGBA') for k,v in palette.items()}
        im.putdata([amber.get(px, px) for px in im.getdata()])
        d.polygon([(13,17),(16,13),(18,17),(16,20)], '#FF7522', '#51250C')
        return luminous(im, name)
    elif name == "sloth":
        night, blue, ice, dream = "#1E3A5F", "#6EC6FF", "#D6E4F0", "#B88CFF"
        for y in (4, 26):
            d.polygon([(5, y+1), (7, y), (24, y), (26, y+1), (24, y+2), (7, y+2)], night)
            d.line((5, y+1, 26, y+1), blue)
            d.line((7, y, 24, y), ice)
            d.line((8, y, 12, y), "#F0FAFF")
            d.line((20, y+2, 24, y+2), dream)
            d.point((6, y+1), ice)
        for x, light in ((7, ice), (24, blue)):
            d.line((x, 7, x, 25), night, 2)
            d.line((x, 8, x, 24), light)
        d.polygon([(9, 7), (22, 7), (21, 11), (17, 15), (22, 21), (22, 25),
                   (9, 25), (9, 21), (14, 15), (10, 11)], night, blue)
        d.line([(9, 7), (10, 11), (14, 15)], ice)
        d.line([(17, 15), (22, 21), (22, 24)], dream)
        d.polygon([(11, 10), (20, 10), (16, 14), (15, 14)], blue)
        d.line((11, 10, 18, 10), ice)
        d.polygon([(10, 24), (15, 20), (16, 20), (21, 24)], dream)
        d.line([(10, 24), (15, 20), (16, 20), (18, 22)], ice)
        d.line((15, 15, 15, 17), ice)
        d.point((16, 15), blue)
        d.point((16, 19), "#F0FAFF")
        glow = Image.new("RGBA", im.size, blue)
        glow.putalpha(im.getchannel("A").filter(ImageFilter.GaussianBlur(2.2)).point(lambda a: a*.82))
        glow.alpha_composite(outline(im, "#090F20"))
        return glow
    elif name == "greed":
        bronze, gold, hi = "#58400A", "#EDBF38", "#FFF6B0"
        d.line((15, 6, 15, 25), bronze, 4)
        d.line((14, 8, 14, 25), hi)
        d.polygon([(6, 27), (15, 22), (25, 27)], bronze, gold)
        d.line([(4, 10), (15, 7), (27, 10)], gold, 3)
        d.line([(4, 9), (15, 6), (27, 9)], hi)
        gem(d, 15, 6, 5, (bronze, gold, hi))
        gem(d, 15, 6, 3, ("#591223", "#9B1D2C", "#FF7755"))
        gem(d, 15, 24, 3, (bronze, gold, hi))
        for x in (6, 25):
            d.line([(x-4, 18), (x, 10), (x+4, 18)], gold)
            d.pieslice((x-5, 14, x+5, 22), 0, 180, bronze, gold)
            d.line((x-5, 18, x+5, 18), hi)
        glow = Image.new("RGBA", im.size, gold)
        glow.putalpha(im.getchannel("A").filter(ImageFilter.GaussianBlur(2.2)).point(lambda a: a*.82))
        glow.alpha_composite(outline(im))
        return glow
    elif name == "lust":
        d.line([(16, 15), (14, 24), (16, 29)], MED, 2)
        for x, s in ((4, 1), (27, -1)):
            d.polygon([(x, 19), (x+7*s, 20), (x+10*s, 25), (x+4*s, 24)], LOW, EDGE)
        for points in (
                [(6, 13), (6, 7), (11, 4), (15, 6), (22, 3), (25, 9), (23, 16), (15, 19)],
                [(4, 9), (11, 11), (18, 18), (14, 21), (8, 18)],
                [(25, 8), (27, 14), (21, 19), (15, 21), (12, 17), (19, 12)],
                [(9, 9), (13, 6), (20, 6), (22, 10), (16, 14), (12, 12)]):
            d.polygon(points, MED, VOID)
            d.line(points[:3], EDGE)
        d.line([(12, 10), (15, 8), (19, 9), (18, 11), (15, 11)], FLASH)
        d.line([(24, 12), (21, 15), (17, 16), (15, 19)], EDGE)
        d.line([(7, 13), (11, 15), (12, 18)], EDGE)
        d.line([(8, 10), (7, 7), (10, 5)], FLASH)
    elif name == "wrath":
        lava, red, ash, white = "#61131A", "#E34238", "#FFC7B2", "#FFF2CC"
        d.polygon([(13, 28), (6, 23), (4, 16), (9, 19), (8, 9), (13, 13), (17, 2),
                   (21, 10), (20, 15), (26, 9), (25, 21), (19, 27), (21, 19), (16, 24)], lava, red)
        d.line([(8,9),(13,13),(17,2)], ash)
        d.polygon([(18, 6), (12, 18), (16, 17), (12, 28), (21, 14), (17, 15)], white, ash)
        d.line([(6, 18), (9, 23), (12, 25)], red, 2)
        d.polygon([(16, 27), (22, 18), (23, 22), (19, 26)], red, ash)
        d.line([(10, 12), (11, 19), (9, 16)], red)
        for x,y in ((5,10),(24,5),(27,20),(11,6)):
            gem(d,x,y,1,(lava,red,ash))
        glow = Image.new("RGBA", im.size, red)
        glow.putalpha(im.getchannel("A").filter(ImageFilter.GaussianBlur(2)).point(lambda a:a*.96))
        glow.alpha_composite(outline(im, "#0E090A"))
        return glow
    elif name == "pride":
        d.polygon([(3, 6), (28, 6), (26, 23), (21, 16), (16, 28), (10, 16), (5, 23)], MED, EDGE)
        d.line((4, 8, 27, 8), VOID, 2)
        d.line((4, 5, 27, 5), FLASH)
        d.line([(6, 12), (10, 14), (15, 10), (21, 14), (25, 12)], VOID, 2)
        gem(d, 15, 15, 4, (LOW, EDGE, FLASH))
        for x, y in ((5, 23), (16, 28), (26, 23)):
            d.ellipse((x-1, y-1, x+1, y+1), EDGE)
    shadow, accent, high = TONES[name]
    colors = dict(zip((LOW, MED, EDGE, FLASH), (shadow, accent, high, '#FFFFFF')))
    mapping = {ImageColor.getcolor(k, 'RGBA'): ImageColor.getcolor(v, 'RGBA') for k,v in colors.items()}
    im.putdata([mapping.get(px, px) for px in im.getdata()])
    return luminous(im, name)


def luminous(im, name):
    glow = Image.new('RGBA', im.size, TONES[name][1])
    glow.putalpha(im.getchannel('A').filter(ImageFilter.GaussianBlur(2.2)).point(lambda a: a*.82))
    glow.alpha_composite(outline(im))
    return glow


def cover():
    im = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(im)
    d.polygon([(3, 6), (22, 2), (28, 6), (28, 26), (9, 30), (3, 27)], BRONZE)
    d.polygon([(6, 24), (26, 21), (28, 25), (8, 29), (5, 27)], "#D4B992")
    d.line((7, 27, 26, 23), "#956C44")
    d.polygon([(3, 6), (23, 2), (28, 22), (7, 26)], SLATE, GOLD)
    d.polygon([(6, 6), (22, 3), (26, 21), (9, 24)], SHADE, BRONZE)
    d.polygon([(8, 7), (21, 4), (24, 20), (11, 22)], VOID, GOLD)
    d.line((4, 7, 7, 24), DEEP, 2)
    for i in (0, 3, 12, 15):
        d.line((3+i//5, 7+i, 7+i//5, 6+i), SUN)
    d.polygon([(20, 24), (24, 23), (25, 30), (23, 28), (21, 30)], DEEP)
    d.line((20, 24, 21, 29), JADE)
    for x, y in [(9, 8), (20, 6), (12, 21), (23, 19)]:
        gem(d, x, y, 2, (BRONZE, GOLD, SUN))
    d.line([(11, 15), (15, 8), (22, 13), (17, 19), (11, 15)], GOLD)
    gem(d, 16, 14, 4)
    d.line((16, 12, 16, 16), VOID)
    return outline(im)


def build():
    files = []
    for sin in SINS:
        path = ASSETS / "textures/gui/seal" / f"{sin}.png"
        save_png(badge(sin), path)
        files.append(path)
    path = ASSETS / "textures/item/apocalypse_book.png"
    save_png(cover(), path)
    write_json(ASSETS / "models/item/apocalypse_book.json",
               {"parent": "minecraft:item/generated", "textures": {"layer0": "sincrown:item/apocalypse_book"}})
    sheet([*files, path], PREVIEWS / "seals.png", 4)
