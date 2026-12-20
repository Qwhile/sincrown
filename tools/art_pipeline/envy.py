"""Native-pixel Envy relics, active and passive glyphs, and the heat gauge."""
from PIL import Image, ImageDraw

from .common import ASSETS, PREVIEWS, save_png, write_json, read_json
from .pixel_art import VOID, SLATE, SILVER, DEEP, JADE, MINT, VIOLET, STEEL, ICE, SHADE, gem, outline
from .preview_renderer import sheet

GOLD, BRASS, SUN = "#E8BE74", "#82532B", "#FFF1BC"
AQUA, TEAL, GULF, LILAC = "#70F0CB", "#18916C", "#082F34", "#C8A0FA"


def paper(size=32):
    im = Image.new("RGBA", (size, size))
    return im, ImageDraw.Draw(im)


def cut(im):
    result = outline(im)
    result.paste((0, 0, 0, 0), (0, 0, *im.size), result.getchannel("A").point(lambda v: 255-v))
    return result


def twinblade():
    im, d = paper()
    # Crescent edge, mirror spine and negative notches on the back of the blade.
    d.polygon([(10,18),(12,13),(16,9),(23,6),(28,1),(29,7),(26,12),
               (26,8),(23,15),(18,17),(19,14),(13,20)], GULF)
    d.polygon([(10,18),(15,10),(23,6),(28,1),(24,9),(19,11),(14,17)], JADE)
    d.polygon([(14,17),(19,11),(24,9),(22,13),(18,14)], DEEP)
    d.polygon([(15,10),(23,6),(20,10),(13,15)], AQUA)
    d.line([(11,16),(16,10),(23,6),(28,1)], ICE)
    d.line([(13,18),(20,11),(25,8),(28,2)], MINT)
    d.line([(18,16),(22,14),(24,10)], TEAL)
    d.line([(26,11),(29,6)], JADE)
    d.line([(19,9),(18,11),(20,12),(16,15)], GULF)
    d.polygon([(8,22),(3,23),(1,26),(3,30),(9,28),(12,24)], GULF)
    d.polygon([(2,25),(8,22),(10,25),(5,28),(2,29),(4,26)], JADE)
    d.line([(1,26),(4,23),(9,22)], ICE)
    d.polygon([(1,30),(2,25),(7,22),(5,26)], TEAL)
    d.line([(1,30),(2,25),(6,23)], ICE)
    d.line([(1,30),(6,25),(8,25)], MINT)
    d.line([(2,30),(9,28),(12,25)], JADE)
    d.line([(5,29),(10,27),(12,24)], TEAL)
    d.line((6,25,15,16), VOID, 5)
    d.line((6,25,15,16), BRASS, 3)
    for k in range(3):
        d.line((5+k*2,24-k*2,7+k*2,26-k*2), GOLD)
    for coords in [[(6,11),(6,16),(9,20),(13,20),(12,16),(9,16)],
                   [(12,19),(12,23),(16,26),(22,25),(17,23),(16,20)]]:
        d.polygon(coords, SILVER)
        d.line(coords[:4], STEEL)
    d.line([(6,11),(8,16),(11,18),(14,18),(16,23),(21,25)], GOLD)
    d.line([(7,13),(8,15),(11,17)], SUN)
    d.line([(12,21),(15,24),(19,25)], ICE)
    gem(d, 12, 19, 4, (BRASS,GOLD,SUN))
    gem(d, 12, 19, 3, (GULF,DEEP,JADE))
    gem(d, 12, 19, 1)
    d.line([(10,10),(11,7),(14,6)], TEAL)
    d.point((11,8), ICE)
    d.line((25,16,23,19), JADE)
    return cut(im)


def mask():
    im, d = paper()
    # Different light on either cheek; eye openings are true holes for the Curios pass.
    for side in (0, 1):
        def xy(points):
            return [(31-x if side else x, y) for x, y in points]
        def face(points, color):
            d.polygon(xy(points), color)
        def edge(points, color):
            d.line(xy(points), color)
        face([(2,3),(9,9),(15,8),(15,29),(10,25),(9,22),(5,21),(4,14)], GULF)
        face([(2,3),(8,9),(14,10),(15,15),(8,13),(4,11)], TEAL if side else JADE)
        face([(2,3),(7,9),(5,10),(4,9)], STEEL if side else ICE)
        edge([(4,11),(9,13),(14,15)], MINT if not side else AQUA)
        face([(5,14),(10,15),(13,17),(11,18),(7,17)], (0,0,0,0))
        edge([(5,14),(10,15),(13,17)], VOID)
        edge([(5,16),(8,18),(12,19)], GOLD if not side else BRASS)
        face([(5,18),(11,20),(15,18),(13,24),(9,21),(6,21)], DEEP if side else TEAL)
        face([(7,19),(11,20),(10,22)], JADE)
        edge([(5,18),(6,21),(9,22),(10,25),(15,29)], STEEL if side else ICE)
        edge([(12,22),(13,25),(15,27)], JADE)
        face([(6,5),(12,8),(14,3),(15,11),(10,11)], SILVER)
        edge([(6,5),(11,8),(14,4)], GOLD)
    gem(d, 15, 9, 5, (GULF,BRASS,SUN))
    gem(d, 15, 9, 4, (GULF,TEAL,MINT))
    d.line([(15,7),(15,11)], VOID)
    d.line([(15,14),(14,19),(15,24)], MINT)
    d.line([(16,14),(17,18),(16,24)], TEAL)
    d.line([(23,8),(21,12),(24,14)], VOID)
    d.line([(24,8),(22,12)], ICE)
    d.line([(21,19),(19,22),(22,23),(19,26)], VOID)
    d.line([(22,19),(20,22),(23,23)], AQUA)
    d.line([(23,23),(20,26)], STEEL)
    d.line([(8,11),(10,12),(8,13)], GULF)
    result = cut(im)
    for x in (6,20):
        for i in range(6):
            y = 15 + (i if x==6 else 5-i)//3
            for j in range(2):
                result.putpixel((x+i,y+j),(0,0,0,0))
    return result


def authority():
    im, d = paper()
    d.ellipse((4,4,26,26), SHADE, BRASS, 2)
    d.arc((4,4,26,26), 135, 308, SUN)
    d.ellipse((7,7,23,23), GULF, JADE)
    d.ellipse((9,9,21,21), VOID, DEEP)
    for sign in (-1,1):
        for i in range(3):
            x = 15 + sign * (14-i*2)
            y = 6 + i*8
            d.polygon([(x,y-3),(x-4*sign,y+2),(x-3*sign,y+5),(x,y+1)], STEEL)
            d.line([(x,y-3),(x-4*sign,y+2)], ICE)
            d.line([(x,y),(x-3*sign,y+4)], DEEP)
    gem(d,15,6,5,(BRASS,GOLD,SUN))
    gem(d,15,6,3,(SHADE,VIOLET,LILAC))
    gem(d,15,24,6,(BRASS,GOLD,SUN))
    gem(d,15,24,4)
    d.polygon([(2,15),(9,11),(15,9),(22,11),(29,15),(21,20),(15,22),(9,20)], VOID)
    d.polygon([(3,15),(10,12),(15,11),(21,12),(27,15),(20,19),(10,19)], TEAL)
    d.line([(2,15),(10,11),(15,10),(22,11),(29,15)], SUN)
    d.line([(4,16),(11,20),(17,21),(25,18)], GOLD)
    d.ellipse((10,10,20,20), GULF, MINT)
    d.ellipse((12,11,18,19), JADE)
    d.polygon([(15,10),(17,15),(15,20),(14,15)], VOID)
    d.line((11,14,14,12), ICE, 2)
    d.point((18,16), MINT)
    return cut(im)


def glyph(name):
    im, d = paper(16)
    if name == "envy_awakening":  # opening lotus, three upward shards
        for x, s in [(1,1),(14,-1)]:
            d.polygon([(x,5),(x+4*s,8),(x+6*s,14),(x+2*s,11)], TEAL)
            d.line([(x,5),(x+2*s,10),(x+5*s,13)], MINT)
        gem(d, 7, 5, 4)
        d.line((7,4,7,7), GULF)
        d.point((12,2), GOLD)
    elif name == "peering_eye":
        d.polygon([(1,8),(5,4),(10,4),(14,8),(10,11),(5,11)], DEEP)
        d.line([(1,8),(5,4),(10,4),(14,8)], ICE)
        d.line([(1,8),(5,11),(10,11),(14,8)], GOLD)
        d.ellipse((5,5,10,10), JADE)
        d.line((8,5,7,10), VOID, 2)
        d.point((7,6), ICE)
        d.line((8,1,8,2), MINT)
        d.line((7,13,7,14), JADE)
    elif name == "omniscient_mimicry":
        d.ellipse((2,2,13,13), VIOLET, LILAC)
        d.ellipse((4,4,11,11), VOID)
        d.polygon([(1,4),(5,7),(8,1),(10,7),(14,4),(12,11),(4,11)], BRASS)
        d.line([(1,4),(5,7),(8,1),(10,7),(14,4)], SUN)
        d.line((4,11,12,11), GOLD)
        gem(d, 8, 9, 4)
        d.line((8,7,8,10), GULF)
        d.point((2,13), ICE)
    elif name == "pilfer_boon":
        gem(d,10,4,3, (BRASS,GOLD,SUN))
        d.polygon([(2,4),(5,8),(10,9),(14,6),(12,11),(7,13),(3,14)], DEEP)
        d.line([(2,4),(5,8),(10,9),(14,6)], MINT)
        d.line([(4,8),(7,10),(12,10),(7,13)], JADE)
        d.line([(2,1),(3,3),(6,4)], STEEL)
    elif name == "strip_armor":
        d.polygon([(1,4),(6,2),(9,3),(6,7),(8,8),(5,12),(2,10)], SILVER)
        d.line([(3,10),(1,4),(6,2),(9,3)], ICE)
        d.polygon([(13,4),(14,10),(9,14),(11,9),(9,8)], STEEL)
        d.line([(12,2),(7,7),(9,8),(5,14)], JADE, 2)
        d.line([(12,2),(7,7),(9,8),(5,14)], MINT)
    elif name == "misfortune":
        for y,s,c in [(4,1,JADE),(11,-1,LILAC)]:
            x = 13 if s>0 else 2
            d.line([(x-11*s,y+2*s),(x-9*s,y),(x,y)], c, 2)
            d.polygon([(x-3*s,y-3),(x+s,y),(x-3*s,y+3)], c)
        gem(d, 8, 8, 2, (BRASS,GOLD,SUN))
    elif name == "hatred":
        for x,y in [(1,4),(5,2),(9,1)]:
            d.polygon([(x,y),(x+3,y+2),(x+5,y+10),(x+2,y+6)], DEEP)
            d.line([(x,y),(x+2,y+4),(x+4,y+10)], JADE)
            d.line((x,y,x+2,y+3), MINT)
        d.line((3,11,13,5), GOLD)
    elif name == "chain_shatter":
        for x,y in [(1,5),(5,1),(13,2),(14,11),(10,14),(2,13)]:
            d.polygon([(x,y),(7,8),((x+8)//2+1,(y+8)//2-1)], TEAL)
            d.line((x,y,7,8), AQUA)
        d.line((6,5,7,7),VOID)
        d.line((8,9,10,9),VOID)
        gem(d,7,8,2, (DEEP,JADE,ICE))
        d.point((7,8),ICE)
        d.point((13,6), GOLD)
        d.point((2,9), GOLD)
    elif name == "catharsis":
        d.polygon([(1,4),(4,2),(8,5),(11,2),(14,5),(13,9),(8,14),(2,9)], DEEP)
        d.line([(1,6),(2,4),(4,2),(8,5),(11,2),(14,5)], AQUA)
        d.line([(2,9),(8,14),(13,9)], JADE)
        d.line((5,8,11,8), SUN, 2)
        d.line((8,5,8,11), SUN, 2)
    elif name == "envy_phantom":
        for x,y,c,l in [(6,1,DEEP,JADE),(1,4,STEEL,MINT)]:
            d.polygon([(x,y+5),(x+4,y),(x+7,y+3),(x+8,y+9),(x+3,y+6),(x,y+9)], c)
            d.line([(x,y+6),(x+1,y+3),(x+4,y),(x+7,y+3)], l)
            d.rectangle((x+2,y+3,x+6,y+5), GULF)
            d.point((x+3,y+4), ICE)
            d.point((x+5,y+4), JADE)
    elif name == "rivalry":
        for x,s,c in [(2,1,JADE),(13,-1,GOLD)]:
            d.line((x,2,x+11*s,13), c, 2)
            d.line((x,2,x+7*s,9), ICE)
            d.line((x+6*s,12,x+10*s,8), c, 2)
        gem(d, 7, 4, 2)
    elif name == "last_reflection":
        d.arc((1,1,14,14), 115, 300, JADE, 2)
        d.arc((1,1,14,14), 310, 435, TEAL, 2)
        d.polygon([(1,8),(1,14),(6,12)], MINT)
        d.polygon([(9,3),(5,8),(8,8),(6,13),(12,6),(9,6)], ICE)
        d.point((13,2), GOLD)
    elif name == "rift_shard":
        d.polygon([(2,12),(6,5),(13,1),(11,10),(6,14)], DEEP)
        d.polygon([(2,12),(6,5),(13,1),(7,9)], AQUA)
        d.line([(2,12),(6,5),(13,1)], ICE)
        d.line([(6,14),(7,9),(13,1)], JADE)
        d.line((12,12,14,9), JADE)
    elif name == "envy_core":
        gem(d, 7, 7, 6, (VIOLET,LILAC,ICE))
        gem(d, 7, 7, 4, (VOID,GULF,DEEP))
        gem(d, 7, 7, 2)
        d.arc((1,4,14,11), 0, 165, GOLD)
        d.point((12,2), SUN)
    else:
        raise ValueError(name)
    return cut(im)


def build():
    def texture(folder, name, image):
        path = ASSETS/"textures"/folder/(name+".png")
        save_png(image, path)
        return path

    items = {"shardblade_of_envy": twinblade(), "mask_of_hollow_envy": mask(), "mark_of_envy": authority(),
             "rift_shard": glyph("rift_shard"), "envy_core": glyph("envy_core")}
    gear = []
    for name, image in items.items():
        gear.append(texture("item", name, image))
        parent = "handheld" if name == "shardblade_of_envy" else "generated"
        write_json(ASSETS/"models/item"/f"{name}.json", {"parent": f"minecraft:item/{parent}",
                   "textures":{"layer0":f"sincrown:item/{name}"}})
    sheet(gear[:3], PREVIEWS/"envy_gear.png", 3)
    nodes = read_json(ASSETS.parents[1]/"data/sincrown/skill_trees/envy.json")["nodes"]
    icons = [texture("skill", node["id"], glyph(node["id"])) for node in nodes]
    sheet(icons, PREVIEWS/"envy_skills.png", 4)
    frame = Image.new("RGBA",(116,10))
    d = ImageDraw.Draw(frame)
    d.polygon([(0,4),(9,1),(106,1),(115,4),(106,8),(9,8)],VOID,STEEL)
    for x in (5,110):
        gem(d,x,4,4,(BRASS,GOLD,SUN))
        gem(d,x,4,2)
    flow = Image.new("RGBA",(100,4))
    for x in range(100):
        for y in range(4):
            color = (AQUA,JADE,TEAL,DEEP)[y] if x < 80 else (SUN,GOLD,"#EC8056",BRASS)[y]
            flow.putpixel((x,y),tuple(bytes.fromhex((GULF if x%10 == 9 else color)[1:])))
    sheet(gear[3:]+[texture("gui","heat_frame",frame),texture("gui","heat",flow)],PREVIEWS/"envy_meter.png",2)
