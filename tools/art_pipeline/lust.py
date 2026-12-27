"""Lust I — segmented thorn steel, velvet, marble and cut rose garnets."""
from PIL import Image, ImageDraw, ImageFont

from .common import ASSETS, PREVIEWS, read_json, save_png, write_json
from .envy import cut, paper
from .pixel_art import gem
from .preview_renderer import sheet

INK, PLUM, ROSE, PINK, MARBLE = "#120A14", "#591735", "#EF528A", "#FFCCD9", "#E3D6D4"
VELVET, WINE, RUBY, BLUSH = "#321630", "#922052", "#B82973", "#FF8EAA"
STEEL, PEWTER, PEARL = "#584056", "#AA8494", "#FFFAEB"


def rose(d, cx, cy):
    """A spiral bud with folded, overlapping outer petals; 13 × 11 pixels."""
    colors = {"p": PLUM, "w": WINE, "r": ROSE, "b": BLUSH, "h": PINK}
    for j, row in enumerate((
            "...bbhr.rrr..",
            "..hrrrbrwwrb.",
            ".brwprbhbrpr.",
            "hrwphbwwrbprb",
            "brprwrhrpwprw",
            "wrpbwpwwprrpp",
            "prrwbrrrbwpbr",
            ".pbrppppwrbrp",
            "..wrrbbbrrwp.",
            "...pwwrrwpp..",
            ".....pppp....")):
        for i, p in enumerate(row):
            if p != ".":
                d.point((cx-6+i, cy-5+j), colors[p])


def drop(d, x, y, size):
    d.polygon([(x,y-size-1),(x+size,y),(x+size-1,y+2),(x,y+3),
               (x-size+1,y+2),(x-size,y)], RUBY, PLUM)
    d.line([(x,y-size),(x-size+1,y),(x,y+2)], ROSE)
    d.point((x-size+1,y), PINK)


def blade():
    im, d = paper()
    # A continuous whip spine through four hinged, hooked marble blades.
    d.line([(11,20),(15,13),(21,10),(27,9),(29,4)], PLUM, 4)
    for edge, barb, facet in (
            ([(10,19),(11,10),(17,9)], (17,17), (14,14)),
            ([(15,13),(16,5),(22,7)], (22,15), (19,10)),
            ([(20,10),(23,4),(27,6)], (27,12), (24,8)),
            ([(25,8),(27,5),(30,1)], (28,9), (28,6))):
        d.polygon(edge + [barb, facet], STEEL, INK)
        d.polygon(edge + [facet], PEWTER)
        d.line(edge, MARBLE)
        d.line(edge[:2], PEARL)
        d.line([edge[0],facet,barb], WINE)
        d.line([edge[0],facet], ROSE)
        d.point(edge[0], PINK)
    for x,y in ((15,12),(20,10),(25,8)):
        d.line((x-2,y-3,x+1,y+1), VELVET)
        d.point((x,y), PEARL)
    # Wrapped grip, pointed pommel and opposing swept quillons.
    d.line((3,28,11,20), VELVET, 5)
    d.line((2,27,10,19), PEWTER)
    for x in (4,6,8):
        d.line((x-1,30-x,x+1,32-x), ROSE)
        d.point((x-1,30-x), PINK)
    gem(d, 3, 28, 2, (WINE, ROSE, PINK))
    d.line((10,20,16,25), PEWTER, 3)
    for pts in ([(2,13),(5,14),(7,18),(11,20),(4,19)],
                [(11,20),(17,23),(20,22),(17,26),(14,26)]):
        d.polygon(pts, STEEL, PEWTER)
        d.line(pts[:3], MARBLE)
    bud, petals = paper(13)
    rose(petals, 6, 6)
    im.alpha_composite(cut(bud).resize((10,10), Image.Resampling.NEAREST), (6,15))
    return cut(im)


def veil():
    im, d = paper()
    # The lower veil has an embroidered scalloped hem and cool shadow pleats.
    d.polygon([(6,6),(25,6),(30,25),(24,22),(20,26),(15,24),(11,27),(6,23),(1,26)],
              VELVET, WINE)
    for x in (2,7,12,17,22,27):
        t = 6 + (x-2)*3//4
        d.polygon([(t,8),(x+2,23),(x,25)], PLUM)
        d.line((t,9,x,22), WINE)
    for x, step in ((2,1),(29,-1)):
        def pt(a, b):
            return x+step*a, b
        d.line([pt(0,24),pt(4,21),pt(9,25),pt(13,23)], RUBY)
        for i, y in ((0,24),(4,21),(9,25)):
            d.point(pt(i,y), PINK)
            d.point(pt(i,y+2), PEWTER)
        # Diamond combs frame the diadem above two pearl chains.
        d.polygon([pt(0,3),pt(7,6),pt(12,5),pt(10,10),pt(2,11)], STEEL, PEWTER)
        d.line([pt(0,3),pt(4,7),pt(9,8)], MARBLE)
        d.line([pt(1,10),pt(5,15),pt(10,13),pt(13,8)], PEWTER)
        for a,b in ((1,10),(3,13),(5,15),(8,14),(10,12)):
            d.point(pt(a,b), PEARL)
        drop(d, *pt(5,18), 2)
    rose(d, 15, 6)
    d.line((15,11,15,15), MARBLE)
    drop(d, 15, 18, 3)
    drop(d, 15, 27, 2)
    return cut(im)


def mark():
    im, d = paper()
    # Open thorn wreath and a three-pronged crown over a suspended bloom.
    for x, s in ((2,1),(29,-1)):
        def pt(a,b):
            return x+s*a,b
        rim = [pt(6,6),pt(2,10),pt(2,17),pt(6,22),pt(13,26)]
        d.line(rim, STEEL, 3, joint="curve")
        d.line(rim, PEWTER, 2)
        d.line(rim[:3], PEARL if s == 1 else MARBLE)
        d.line([pt(3,11),pt(4,17),pt(8,22),pt(13,24)], ROSE)
        for a,b in ((2,14),(4,20),(9,24)):
            d.polygon([pt(a,b),pt(a-3,b-2),pt(a+1,b+1),pt(a+3,b-3)], WINE)
            d.line([pt(a-3,b-2),pt(a,b),pt(a+3,b-3)], BLUSH)
        d.polygon([pt(3,2),pt(11,6),pt(13,2),pt(13,8),pt(7,9)], STEEL, PEWTER)
        d.line([pt(3,2),pt(11,6),pt(13,2)], MARBLE)
        d.line([pt(7,9),pt(13,7)], ROSE)
    rose(d, 15, 15)
    gem(d, 15, 4, 3, (WINE, ROSE, PINK))
    gem(d, 15, 26, 4, (PLUM, ROSE, PINK))
    return cut(im)


def core():
    im, d = paper()
    # A suspended bifid crystal. Keep broad facets free of surface engravings.
    d.polygon([(4,11),(10,5),(15,9),(20,5),(27,11),(26,16),(15,27),(5,16)], PLUM, RUBY)
    d.polygon([(5,11),(10,6),(15,10),(20,6),(26,11),(22,16),(10,16)], ROSE)
    d.polygon([(5,11),(11,12),(10,16)], BLUSH)
    d.polygon([(10,16),(15,10),(20,16),(15,25)], RUBY)
    d.polygon([(10,16),(15,17),(15,25)], ROSE)
    d.polygon([(20,16),(20,7),(26,11)], WINE)
    d.line([(5,11),(10,6),(14,10)], PINK, 2)
    d.line([(16,10),(20,6),(22,7)], BLUSH)
    d.line([(10,16),(15,17),(20,16),(25,11)], BLUSH)
    d.line((15,17,15,24), PINK)
    d.line((8,10,10,8), PEARL)
    # Slender metal claws wrap the cut lower edges.
    for x, s in ((1,1),(30,-1)):
        def pt(a,b):
            return x+s*a,b
        d.polygon([pt(0,11),pt(4,17),pt(8,19),pt(6,16),pt(12,23),pt(14,28),
                   pt(9,24),pt(3,22),pt(5,21),pt(1,18)], STEEL, PEWTER)
        d.line([pt(0,11),pt(4,17),pt(8,19)], MARBLE)
        d.line([pt(4,22),pt(9,23),pt(13,27)], MARBLE)
        gem(d, *pt(3,5), 2, (RUBY, ROSE, PINK))
    gem(d, 15, 4, 3, (WINE, ROSE, PINK))
    d.line((15,26,15,29), BLUSH)
    return cut(im)


def petal():
    im, d = paper(16)
    d.polygon([(1,14),(4,9),(5,4),(9,1),(11,3),(14,3),(14,7),(10,11),(5,12)], WINE)
    d.polygon([(2,13),(5,8),(5,4),(9,1),(11,3),(14,3),(10,5),(7,10)], ROSE)
    d.line([(5,6),(6,4),(9,2)], PINK)
    d.line([(6,11),(10,9),(13,5)], BLUSH)
    d.polygon([(7,11),(13,10),(9,13)], PLUM)
    d.line((7,11,13,10), RUBY)
    d.line([(2,13),(2,8),(4,10)], MARBLE)
    return cut(im)


def glyph(key):
    im, d = paper(16)
    if key == "lust_awakening":
        rose(d, 7, 7)
        d.line([(2,11),(7,14),(13,10)], RUBY)
        d.line([(4,12),(2,9),(6,12)], ROSE)
    elif key == "crimson_bond":
        for x, s in ((1,1),(14,-1)):
            d.line([(x+7*s,5),(x+4*s,2),(x+s,2),(x,5),(x+s,8),(x+7*s,14)], ROSE, 2)
            d.line([(x+6*s,5),(x+4*s,3),(x+s,3),(x,5)], PINK)
        d.line([(1,8),(5,8),(7,6),(9,10),(11,8),(14,8)], MARBLE)
    elif key == "thorn_kiss":
        d.polygon([(1,7),(5,4),(7,5),(10,4),(14,7),(10,11),(5,11)], WINE)
        d.line([(1,7),(5,4),(7,5),(10,4),(14,7)], ROSE, 2)
        d.line([(4,5),(5,4),(6,5)], PINK)
        d.line([(2,7),(7,8),(12,7)], INK)
        d.line((5,10,9,10), BLUSH)
        for x in (4,10):
            d.polygon([(x,7),(x+1,10),(x+2,7)], MARBLE)
        d.point((11,13), ROSE)
    elif key == "shared_agony":
        d.line([(3,11),(7,3),(12,11),(3,11)], ROSE, 2)
        d.line([(3,11),(7,3),(12,11)], BLUSH)
        for x,y in ((3,11),(7,3),(12,11)):
            gem(d,x,y,2,(WINE, ROSE, PINK))
        d.point((7,8), PEARL)
    elif key == "devoted_finale":
        d.polygon([(2,10),(6,9),(3,4),(7,6),(9,1),(10,6),(14,4),(11,9),(14,12),(8,11),(5,14),(5,11)], RUBY)
        d.line([(2,10),(6,9),(3,4),(7,6),(9,1)], BLUSH)
        gem(d, 8, 8, 3, (WINE, ROSE, PINK))
        d.point((1,5), PINK)
        d.point((12,2), ROSE)
    elif key == "silk_step":
        for x, y, s, c in ((1,5,1,BLUSH),(14,10,-1,ROSE)):
            d.line((x,y,x+12*s,y), c, 2)
            d.polygon([(x+7*s,y-3),(x+13*s,y),(x+7*s,y+3)], c)
            d.line((x+7*s,y-3,x+12*s,y), MARBLE)
            d.point((x+s,y), PINK)
    elif key == "scent_snare":
        for i,c in ((0, RUBY),(4, ROSE)):
            d.arc((2,7-i,13,13-i), 135, 420, c, 2)
            d.line((3,8-i,6,7-i), PINK)
        d.line([(7,14),(5,10),(10,5),(8,1)], BLUSH)
        d.point((8,2), PEARL)
    elif key == "unbroken_thread":
        d.line([(8,8),(5,5),(3,5),(1,7),(1,9),(3,11),(5,11),(11,5),
                (13,5),(14,7),(14,9),(12,11),(10,11),(8,9)], ROSE, 2)
        d.line([(1,8),(3,5),(5,5),(10,10),(12,10)], PINK)
        d.line([(5,11),(11,5),(13,5)], BLUSH)
        d.line((7,1,7,3), BLUSH)
        d.point((7,14), PINK)
    elif key == "thorn_vow":
        d.polygon([(2,2),(7,4),(13,2),(12,9),(7,14),(3,9)], PLUM, ROSE)
        d.line([(2,2),(7,4),(13,2)], PINK)
        d.line([(1,5),(4,8),(1,8)], MARBLE)
        d.line([(14,5),(11,8),(14,8)], MARBLE)
        drop(d, 7, 8, 2)
    elif key == "velvet_leech":
        d.polygon([(7,1),(12,8),(11,11),(8,14),(5,13),(3,10),(3,8)], WINE, ROSE)
        d.line([(4,10),(4,8),(7,2)], BLUSH)
        d.line((5,7,6,5), PINK)
        d.line((8,6,8,12), PEARL, 2)
        d.line((5,9,11,9), PEARL, 2)
    elif key == "scapegoat_oath":
        d.polygon([(3,3),(6,1),(10,1),(13,4),(12,9),(10,10),(10,13),(6,13),(6,11),(3,9)], PEWTER, MARBLE)
        for x in (4,9):
            d.rectangle((x,5,x+2,7), INK)
            d.point((x+1,6), ROSE)
        d.line((7,10,7,13), STEEL)
        d.line([(11,1),(7,7),(9,7),(3,14)], ROSE, 2)
        d.line((11,1,7,7), PINK)
    elif key == "crimson_theater":
        for x,s in ((1,1),(14,-1)):
            d.polygon([(x,2),(x+6*s,2),(x+2*s,9),(x+4*s,13),(x,14)], WINE, ROSE)
            d.line((x+4*s,2,x+s,8), BLUSH)
            d.line((x,9,x+2*s,9), MARBLE)
        d.line((1,1,14,1), MARBLE)
        gem(d, 7, 9, 2, (RUBY, ROSE, PINK))
        d.line((5,14,10,14), ROSE)
    else:
        raise ValueError(key)
    return cut(im)


def emblem():
    im, d = paper()
    for x,s in ((4,1),(27,-1)):
        def pt(a,b):
            return x+s*a,b
        d.line([pt(12,23),pt(3,19),pt(0,11),pt(6,6),pt(11,10)], RUBY, 2)
        d.line([pt(12,26),pt(1,16),pt(0,11),pt(5,6),pt(10,8)], ROSE)
        d.line([pt(0,11),pt(5,6),pt(10,8)], PINK)
        for a,b in ((1,15),(5,20)):
            d.polygon([pt(a,b),pt(a-3,b-1),pt(a+3,b+3),pt(a+3,b-3)], RUBY)
            d.line([pt(a-3,b-1),pt(a,b),pt(a+3,b-3)], BLUSH)
        d.line([pt(3,7),pt(3,3),pt(6,6)], BLUSH)
    rose(d, 15, 15)
    gem(d, 15, 26, 3, (WINE, ROSE, PINK))
    return cut(im)


def wing():
    im = Image.new("RGBA", (32,16))
    d = ImageDraw.Draw(im)
    for x,y in ((7,6),(14,9),(21,11)):
        d.polygon([(x-2,y),(x,y-5),(x+2,y+1),(x+4,y+5)], RUBY)
        d.line([(x,y-5),(x,y),(x+3,y+4)], BLUSH)
    d.line([(1,1),(8,6),(19,8),(30,14)], ROSE, 2)
    d.line([(1,1),(8,5),(19,7),(30,13)], PINK)
    d.line([(7,13),(16,11),(24,5),(29,2)], WINE, 3)
    d.line([(7,13),(16,11),(24,5),(29,2)], ROSE)
    d.line([(7,12),(16,10),(24,4),(29,2)], BLUSH)
    d.line([(11,14),(19,13),(28,8)], RUBY)
    d.point((19,8), PEARL)
    return im


def gaze_petal():
    im, d = paper(16)
    d.polygon([(8,14),(2,7),(2,4),(5,1),(8,3),(11,1),(13,4),(13,7)], RUBY)
    d.polygon([(8,14),(2,6),(3,3),(5,1),(8,3),(11,1),(10,6)], ROSE)
    d.line([(2,6),(3,3),(5,2),(7,3)], PINK)
    d.line([(9,10),(12,6),(12,4)], BLUSH)
    d.line([(8,13),(8,8),(6,6)], WINE)
    return im


def frame(w, h):
    im = Image.new("RGBA", (w,h))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((1,1,w-2,h-2), 6, INK, PLUM, 2)
    d.line((8,1,w-9,1), PEWTER)
    d.line((9,h-2,w-10,h-2), WINE)
    for x,s in ((4,1),(w-5,-1)):
        for y,t in ((1,1),(h-2,-1)):
            d.line([(x,y+5*t),(x+5*s,y),(x+19*s,y)], ROSE if t == 1 else RUBY)
            d.line([(x+3*s,y+t),(x+9*s,y+2*t),(x+13*s,y)], WINE)
            d.point((x+6*s,y), PINK)
            d.point((x+16*s,y+2*t), BLUSH)
        d.polygon([(x-3,h//2),(x,2),(x+3,h//2),(x,h-3)], VELVET, PEWTER)
        gem(d, x, h//2, 3, (WINE, ROSE, PINK))
    return cut(im)


def learned():
    im, d = paper(26)
    d.rounded_rectangle((2,2,23,23), 7, INK, WINE, 2)
    d.line([(2,15),(2,8),(8,2),(17,2),(23,8)], BLUSH)
    d.line([(2,17),(8,23),(17,23),(23,17)], ROSE)
    for x in (4,21):
        for y in (4,21):
            gem(d, x, y, 2, (WINE, ROSE, PINK))
    d.line([(10,21),(12,23),(15,20)], ROSE, 2)
    d.line([(10,21),(12,23),(15,20)], MARBLE)
    return cut(im)


def preview(ui, active):
    scene = Image.new("RGBA", (128,120), "#231A2A")
    scene.alpha_composite(ui["title"], (9,2))
    scene.alpha_composite(ui["plate"], (6,19))
    for i, icon in enumerate(active):
        x = 6+30*i
        scene.alpha_composite(ui["learned"], (x,51))
        scene.alpha_composite(icon.resize((14,14), Image.Resampling.NEAREST), (x+6,57))
    scene.alpha_composite(ui["wing"], (14,83))
    scene.alpha_composite(ui["wing"].transpose(Image.Transpose.FLIP_LEFT_RIGHT), (68,83))
    scene.alpha_composite(ui["mark"], (41,81))
    scene.alpha_composite(ui["petal"], (105,89))
    board = scene.resize((768,720), Image.Resampling.NEAREST)
    d = ImageDraw.Draw(board)
    for y, label, c in ((10,"Karma 1100 / IV",MARBLE),(29,"Bonds  3/5   +8",PINK),(40,"Pain  32 / 46",ROSE)):
        d.text((384, y*6), label, c, ImageFont.load_default(46), anchor="mm")
    save_png(board, PREVIEWS/"lust_ui.png")


def build():
    def texture(folder, key, image):
        path = ASSETS/"textures"/folder/f"{key}.png"
        save_png(image, path)
        return path

    gear = {"thorn_whipblade": blade(), "crimson_veil": veil(), "mark_of_lust": mark(),
            "lust_core": core(), "thorn_petal": petal()}
    for key in gear:
        kind = "handheld" if key == "thorn_whipblade" else "generated"
        write_json(ASSETS/"models/item"/f"{key}.json", {"parent": "minecraft:item/"+kind,
                   "textures": {"layer0": "sincrown:item/"+key}})
    sheet([texture("item",k,v) for k,v in gear.items()], PREVIEWS/"lust_gear.png", 5)
    nodes = read_json(ASSETS.parents[1]/"data/sincrown/skill_trees/lust.json")["nodes"]
    skills = {n["id"]: glyph(n["id"]) for n in nodes}
    sheet([texture("skill",k,v) for k,v in skills.items()], PREVIEWS/"lust_skills.png", 4)
    ui = {"title": frame(110,16), "plate": frame(116,30), "learned": learned(),
          "mark": emblem(), "wing": wing(), "petal": gaze_petal()}
    for key, image in ui.items():
        texture("gui", "lust_"+key, image)
    preview(ui, [skills[n["id"]] for n in nodes if "slot" in n])


if __name__ == "__main__":
    build()
