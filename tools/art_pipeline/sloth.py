"""Sloth: stopped clocks, moonstone inlays and a fringed night veil."""
from PIL import Image, ImageDraw, ImageFont

from .common import ASSETS, PREVIEWS, read_json, save_png, write_json
from .envy import paper, cut
from .pixel_art import VOID, SLATE
from .preview_renderer import sheet

SILVER, NIGHT, ICE, BLUE, DREAM = '#ABC8EF', '#38578D', '#F0FAFF', '#8EE0FF', '#C8A0FF'


def star(d, x, y, color=BLUE, center=ICE):
    d.line((x-1,y,x+1,y), color)
    d.line((x,y-2,x,y+2), color)
    d.point((x,y), center)


def moon(d, x, y, r, shadow=VOID):
    box = (x-r,y-r,x+r,y+r)
    d.ellipse(box, BLUE)
    d.arc(box, 140, 270, ICE)
    d.ellipse((x-r+3,y-r,x+r,y+r-3), shadow)
    d.arc(box, 40, 105, DREAM)


def hammer():
    im, d = paper()
    # Steel tang, diagonally wrapped grip and a flared collar under the dial.
    d.line((4,27,21,10), NIGHT, 5)
    d.line((3,26,20,9), SILVER)
    d.line((4,27,21,10), BLUE)
    for x in (5,8,11):
        d.line((x-1,29-x,x+3,33-x), SLATE)
        d.line((x-1,30-x,x+2,33-x), SILVER)
    d.line((3,25,12,16), BLUE)
    d.line((6,22,8,20), ICE)
    d.polygon([(1,26),(4,25),(7,28),(5,30),(2,30)], NIGHT, SILVER)
    d.line((2,27,4,29), BLUE)
    d.polygon([(10,16),(13,14),(18,19),(16,22)], SLATE, SILVER)
    d.line((11,16,15,20), BLUE)
    d.polygon([(20,6),(26,4),(28,6),(26,12)], NIGHT, SILVER)
    d.line((23,6,26,5), ICE)
    # Bevel both striking faces, with a brighter rim on the upper one.
    d.polygon([(6,9),(14,1),(30,17),(22,25)], SLATE, SILVER)
    d.polygon([(9,9),(15,3),(28,16),(22,22)], NIGHT)
    d.line((15,3,28,16), ICE)
    d.line((8,10,22,24), NIGHT, 2)
    for a in (0,13):
        d.polygon([(5+a,8+a),(12+a,1+a),(15+a,1+a),(17+a,3+a),
                   (7+a,13+a),(5+a,11+a)], SILVER, SLATE)
        d.line((5+a,8+a,12+a,1+a), ICE)
        d.line((6+a,10+a,14+a,2+a), NIGHT, 2)
        d.line((7+a,10+a,14+a,3+a), BLUE)
        d.line((7+a,12+a,16+a,3+a), ICE if not a else DREAM)
    d.ellipse((11,6,23,18), NIGHT, SILVER)
    d.arc((11,6,23,18), 165, 292, ICE)
    d.ellipse((13,8,21,16), VOID, BLUE)
    for p in ((14,12),(20,12),(17,15)):
        d.point(p, DREAM)
    d.line([(17,9),(17,12),(19,11)], ICE)
    return cut(im)


def bow_frame(stage=0):
    im, d = paper()
    upper = [(11, 3), (17, 4), (22, 7), (26, 11), (28, 16)]
    lower = [(11, 29), (17, 28), (22, 25), (26, 21), (28, 16)]
    for points in (upper, lower):
        for width, color in ((5, NIGHT), (3, SILVER), (1, BLUE)):
            for i in range(len(points) - 1):
                d.line((*points[i], *points[i + 1]), fill=color, width=width)
        d.line([(12, 4), (18, 5), (22, 8), (26, 12)], ICE)
        d.point((16, 5), ICE)
    # Moonstone flakes riveted along the limbs.
    for x, y in ((18, 6), (23, 10), (25, 14), (18, 26), (23, 22), (25, 18)):
        star(d, x, y, DREAM if y < 16 else BLUE, ICE)
    # Clock-face grip where the bow is held.
    d.ellipse((22, 12, 30, 20), SLATE, SILVER)
    d.ellipse((24, 14, 28, 18), VOID, BLUE)
    d.line([(26, 15), (26, 16), (27, 15)], DREAM)
    d.point((27, 17), ICE)
    # The string pulls toward the archer as charge grows.
    mid = (11 - (0, 3, 5)[stage], 16)
    d.line((11, 3, *mid), BLUE, 2)
    d.line((*mid, 11, 29), BLUE, 2)
    d.line((11, 3, *mid), ICE)
    d.line((*mid, 11, 29), ICE)
    if stage:
        d.line((mid[0], mid[1], 29, 16), NIGHT, 4)
        d.line((mid[0], mid[1], 29, 16), SILVER, 2)
        d.line((mid[0] + 1, 16, 28, 16), ICE)
        d.polygon([(29, 13), (32, 16), (29, 19), (27, 16)], SILVER, ICE)
        d.point((mid[0], 16), DREAM)
    # White stasis powder gathers at the nock.
    for x, y in ((mid[0] - 2, 13), (mid[0] + 1, 11), (mid[0] - 3, 18), (mid[0] + 2, 20)):
        d.point((max(0, x), y), ICE)
    return cut(im)


def arrow_icon():
    im, d = paper()
    d.line((5, 27, 26, 6), NIGHT, 5)
    d.line((5, 27, 26, 6), SILVER, 3)
    d.line((7, 25, 27, 5), ICE)
    d.polygon([(25, 3), (30, 2), (29, 7), (26, 6)], SILVER, ICE)
    for x, y in ((4, 23), (7, 27), (3, 26)):
        d.polygon([(x, y), (x + 4, y - 3), (x + 4, y + 1)], DREAM, SILVER)
        d.point((x + 1, y), ICE)
    for x, y in ((11, 21), (15, 17), (19, 13)):
        d.point((x, y), ICE)
        d.point((x + 2, y + 2), BLUE)
    return cut(im)


def crown():
    im, d = paper()
    # A scalloped veil hangs below the rigid circlet; the beads follow its folds.
    for a in range(4):
        x = 4+6*a
        y = 24 if a in (0,3) else 28
        d.polygon([(x,12),(x+6,12),(x+6,y-3),(x+3,y),(x,y-3)], NIGHT, SLATE)
        d.polygon([(x+1,15),(x+3,17),(x+2,y-3),(x+1,y-5)], SILVER if a == 0 else DREAM)
        d.line([(x,y-4),(x+3,y-1),(x+6,y-4)], BLUE)
        d.point((x+3,y+1), ICE)
    for side in (0,1):
        def wing(points, color, edge):
            d.polygon([(31-x if side else x,y) for x,y in points], color, edge)
        wing([(7,4),(13,10),(15,14),(8,13)], SLATE, SILVER)
        wing([(1,6),(7,11),(12,11),(15,3),(16,17),(5,16)], NIGHT, SILVER)
        wing([(2,7),(6,12),(13,13),(14,15),(5,14)], SLATE, BLUE if side else ICE)
        x = 27 if side else 4
        d.line((x,14,x,25), SILVER)
        star(d,x,25,DREAM)
        d.point((x,18), ICE)
    d.polygon([(15,1),(21,12),(16,20),(10,12)], SLATE, SILVER)
    d.line([(11,12),(15,2),(18,7)], ICE)
    d.polygon([(15,5),(19,12),(16,18),(12,12)], NIGHT, BLUE)
    d.polygon([(15,8),(17,12),(15,15),(14,12)], DREAM)
    d.line((15,9,15,12), ICE)
    return cut(im)


def mark():
    im, d = paper()
    # An eyelid suspended within a split lunar seal.
    for side in (0,1):
        def path(points):
            return [(31-x if side else x,y) for x,y in points]
        rim = path([(2,7),(6,12),(7,18),(11,22),(15,24),(15,27),(7,24),(2,18)])
        d.polygon(rim, NIGHT, SILVER)
        d.line(rim[:5], BLUE, 2)
        d.line(rim[:3], SILVER if side else ICE)
        d.line(path([(4,18),(8,22),(12,24)]), DREAM)
        d.line(path([(7,9),(11,5),(13,5)]), SILVER)
        d.line(path([(7,11),(11,15),(15,16)]), BLUE, 2)
        d.line(path([(7,10),(11,14),(15,15)]), ICE)
        for x,y in ((9,14),(12,16)):
            d.line(path([(x,y),(x-1,y+2)]), DREAM)
    d.polygon([(15,1),(17,6),(21,7),(17,9),(15,13),(14,9),(10,7),(14,6)], BLUE)
    d.line((15,3,15,9), ICE)
    d.polygon([(15,20),(19,25),(15,30),(12,25)], NIGHT, SILVER)
    star(d,15,25,DREAM)
    return cut(im)


def glyph(key):
    im, d = paper(16)
    if key == 'sloth_core':
        d.polygon([(1,6),(5,1),(11,2),(14,6),(12,12),(7,14),(2,11)], NIGHT, SILVER)
        d.line([(1,6),(5,1),(10,2)], ICE)
        d.line([(2,9),(7,13),(12,10),(13,6)], DREAM)
        moon(d,7,7,4,NIGHT)
        d.point((10,5), ICE)
    elif key == 'sloth_awakening':
        moon(d,7,8,6)
        star(d,10,5)
        d.point((13,2), DREAM)
    elif key == 'inert_poise':
        d.polygon([(2,4),(7,1),(13,4),(13,10),(8,14),(2,10)], NIGHT, SILVER)
        d.line([(2,8),(2,4),(7,1),(11,3)], ICE)
        d.line((6,5,6,10), BLUE, 2)
        d.line((9,5,9,10), BLUE, 2)
        d.line((6,5,7,5), ICE)
    elif key == 'heavy_slump':
        d.line((3,12,11,4), NIGHT, 3)
        d.line((2,12,9,5), ICE)
        d.polygon([(4,5),(8,1),(14,7),(10,11)], NIGHT, SILVER)
        d.line([(4,5),(8,1),(10,3)], ICE)
        d.line((6,6,9,3), BLUE, 2)
        d.line((9,9,12,6), DREAM)
        d.line([(2,8),(1,5),(2,3)], BLUE)
        d.line([(7,13),(9,14),(12,14),(14,12)], DREAM)
        d.point((10,12), ICE)
    elif key == 'crushing_inertia':
        d.polygon([(5,1),(10,1),(10,6),(14,5),(8,12),(1,5),(5,6)], NIGHT, BLUE)
        d.line([(5,2),(5,6),(2,6),(7,11)], ICE)
        d.line([(7,3),(7,8),(8,9),(10,7)], BLUE)
        d.line([(1,11),(4,13),(6,13),(8,14),(10,12),(14,11)], DREAM)
    elif key == 'lingering_weight':
        d.ellipse((5,1,10,6), SLATE, SILVER)
        d.arc((5,1,10,6), 175, 275, ICE)
        d.polygon([(4,5),(11,5),(13,10),(2,10)], NIGHT, BLUE)
        d.line([(2,10),(4,5),(9,5)], ICE)
        d.line((5,7,4,9), SILVER)
        d.arc((1,9,14,14), 0, 180, DREAM)
    elif key == 'sloth_blink':
        for x,y,n in ((1,5,4),(2,8,2),(1,11,4)):
            d.line((x,y,x+n,y-1), BLUE)
            d.point((x+n,y-1), ICE)
        d.polygon([(10,1),(14,7),(10,14),(6,7)], VOID, DREAM)
        d.line([(10,1),(6,7),(8,11)], ICE)
        star(d,10,7)
    elif key == 'cloud_drift':
        d.polygon([(1,8),(3,5),(5,5),(7,2),(10,2),(12,6),(14,7),(13,9),(2,9)], NIGHT, BLUE)
        d.line([(1,8),(3,5),(5,5),(7,2),(10,2),(11,4)], ICE)
        d.line([(5,7),(7,5),(9,6)], SILVER)
        d.line([(2,12),(10,12),(12,11)], BLUE)
        d.line((4,14,7,14), DREAM)
    elif key == 'dream_anchor':
        d.ellipse((5,1,10,6), NIGHT, BLUE)
        d.arc((5,1,10,6), 180, 300, ICE)
        d.line((7,5,7,13), SILVER, 2)
        d.line((4,7,11,7), ICE)
        d.line([(2,9),(4,12),(7,13),(11,12),(13,9)], BLUE, 2)
        d.polygon([(1,8),(4,9),(1,11)], ICE)
        d.polygon([(14,8),(11,9),(14,11)], ICE)
        d.point((7,3), DREAM)
    elif key == 'stasis_veil':
        d.polygon([(1,12),(4,3),(8,1),(12,4),(14,12),(10,10),(7,14),(5,10)], NIGHT, SILVER)
        d.line([(1,12),(4,3),(8,1),(11,3)], ICE)
        d.line([(4,11),(6,5),(8,3),(10,5),(12,11)], BLUE)
        star(d,8,8,DREAM)
    elif key == 'deferred_pain':
        d.polygon([(3,2),(12,2),(11,5),(8,8),(12,11),(12,13),(3,13),(3,11),(7,8),(4,5)], NIGHT, SILVER)
        d.line((2,2,13,2), ICE, 2)
        d.line((2,13,13,13), BLUE, 2)
        d.polygon([(5,5),(10,5),(7,8)], DREAM)
        d.polygon([(5,12),(7,10),(10,12)], BLUE)
        d.point((7,9), ICE)
    elif key == 'shared_stillness':
        for x,c in ((4,BLUE),(11,DREAM)):
            d.ellipse((x-2,5,x+2,9), NIGHT, c)
            d.point((x-1,6), ICE)
            d.line([(x-3,14),(x-2,11),(x+2,11),(x+3,14)], c)
        d.line([(3,3),(7,1),(12,3)], ICE)
        d.point((7,3), BLUE)
    elif key == 'eternal_slumber':
        d.ellipse((1,1,14,14), NIGHT, BLUE)
        d.arc((1,1,14,14), 175, 280, ICE, 2)
        d.arc((1,1,14,14), 10, 134, DREAM, 2)
        d.ellipse((4,4,11,11), VOID)
        d.line([(7,4),(7,8),(10,7)], ICE)
        for x,y in ((3,8),(12,8),(7,12)):
            d.point((x,y), BLUE)
    else:
        raise ValueError(key)
    return cut(im)


def frame(w, h):
    im = Image.new('RGBA',(w,h))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((1,1,w-2,h-2), 5, VOID, NIGHT, 2)
    d.line((6,1,w-7,1), SILVER)
    d.line((8,h-2,w-9,h-2), SLATE)
    y = h//2
    for side in (0,1):
        x = w-5 if side else 4
        step = -1 if side else 1
        for v,dy in ((1,1),(h-2,-1)):
            d.line([(x,v+4*dy),(x+4*step,v),(x+14*step,v)], BLUE if v == 1 else SILVER)
            d.point((x+6*step,v+2*dy), DREAM)
        d.polygon([(x-3,y),(x,y-5),(x+3,y),(x,y+5)], NIGHT, SILVER)
        d.line((x-3,y,x,y-5), ICE)
        star(d,x,y)
    if h == 32:
        d.rectangle((8,13,107,18), SLATE, NIGHT)
        # Mark the last occupied pixel at Java's rounded 50%, 75% and 100%.
        for n in (49,74,98):
            x = 9+n-1
            d.line((x-1,13,x+1,13), ICE)
            d.line((x-1,18,x+1,18), BLUE)
            d.point((x,19), ICE)
    return cut(im)


def bar(color):
    im = Image.new('RGBA',(98,4))
    d = ImageDraw.Draw(im)
    for y,c in enumerate((color,color,color,NIGHT)):
        d.line((0,y,97,y), c)
    for x in range(0,98,12):
        d.line((x,0,x+6,0), ICE)
        d.line((x+8,2,x+10,0), NIGHT)
        d.point((x+4,3), color)
    return im


def slot(focus):
    im, d = paper(32)
    if not focus:
        d.rounded_rectangle((1,1,30,30), 7, VOID, NIGHT, 3)
        d.rounded_rectangle((4,4,27,27), 5, '#101A30', BLUE)
        d.line([(5,8),(8,5),(16,5)], ICE)
        d.line([(15,26),(23,26),(26,23)], DREAM)
    else:
        d.rounded_rectangle((1,1,30,30), 8, outline=BLUE)
        for angle in (0,90,180,270):
            d.arc((3,3,28,28), angle+25, angle+65, DREAM)
    for x in (5,26):
        for y in (5,26):
            star(d,x,y,ICE if x+y < 32 else DREAM)
    return im


def preview(ui, skills):
    board = Image.new('RGBA',(124,130),SLATE)
    board.alpha_composite(ui['title'], (7,2))
    for y,fill in ((21,49),(56,74)):
        board.alpha_composite(ui['plate'], (4,y))
        if fill == 74:
            board.alpha_composite(ui['prime'], (13,y+14))
        board.alpha_composite(ui['flow'].crop((0,0,fill,4)), (13,y+14))
    for i,key in enumerate(('heavy_slump','sloth_blink','stasis_veil','eternal_slumber')):
        x = 4+29*i
        board.alpha_composite(ui['learned'].resize((26,26), Image.Resampling.NEAREST), (x,96))
        board.alpha_composite(skills[key].resize((14,14), Image.Resampling.NEAREST), (x+6,102))
        if i == 3:
            board.alpha_composite(ui['focus'], (x-3,93))
    board = board.resize((620,650),Image.Resampling.NEAREST)
    d = ImageDraw.Draw(board)
    for y,text,c in ((10,'Karma 1100 / IV',ICE),(29,'50 / 100',ICE),(45,'50%',BLUE),
                     (64,'75 / 100   +25',ICE),(80,'100%',DREAM)):
        d.text((310,5*y), text, c, ImageFont.load_default(40), anchor='mm')
    save_png(board,PREVIEWS/'sloth_ui.png')


def build():
    def texture(folder, key, image):
        path = ASSETS/'textures'/folder/(key+'.png')
        save_png(image, path)
        return path

    nodes = read_json(ASSETS.parents[1]/'data/sincrown/skill_trees/sloth.json')['nodes']
    skills = {n['id']: glyph(n['id']) for n in nodes}
    gear = {'stasis_hammer': hammer(), 'veil_crown': crown(), 'mark_of_sloth': mark(),
            'sloth_core': glyph('sloth_core'), 'stasis_bow': bow_frame(0),
            'stasis_bow_pulling_0': bow_frame(0), 'stasis_bow_pulling_1': bow_frame(1),
            'stasis_bow_pulling_2': bow_frame(2)}
    for key in gear:
        kind = 'handheld' if key == 'stasis_hammer' else 'generated'
        write_json(ASSETS/'models/item'/f'{key}.json', {'parent': 'minecraft:item/'+kind,
                   'textures': {'layer0': 'sincrown:item/'+key}})
    bow_display = {
        'thirdperson_righthand': {'rotation': [0, -90, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
        'thirdperson_lefthand': {'rotation': [0, 90, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
        'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [0, 0, 0], 'scale': [.6, .6, .6]},
        'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [0, 0, 0], 'scale': [.6, .6, .6]},
    }
    write_json(ASSETS/'models/item'/'stasis_bow.json', {
        'parent': 'minecraft:item/generated', 'textures': {'layer0': 'sincrown:item/stasis_bow'},
        'display': bow_display,
        'overrides': [
            {'predicate': {'sincrown:pulling': 1}, 'model': 'sincrown:item/stasis_bow_pulling_0'},
            {'predicate': {'sincrown:pulling': 1, 'sincrown:pull': .4}, 'model': 'sincrown:item/stasis_bow_pulling_1'},
            {'predicate': {'sincrown:pulling': 1, 'sincrown:pull': .8}, 'model': 'sincrown:item/stasis_bow_pulling_2'},
        ]})
    arrow_path = ASSETS/'textures/entity/stasis_arrow.png'
    save_png(arrow_icon(), arrow_path)
    sheet([texture('item',k,v) for k,v in gear.items()] + [arrow_path], PREVIEWS/'sloth_gear.png', 4)
    sheet([texture('skill',k,v) for k,v in skills.items()], PREVIEWS/'sloth_skills.png', 4)
    ui = {'title': frame(110,16), 'plate': frame(116,32), 'flow': bar(BLUE), 'prime': bar(DREAM),
          'learned': slot(False), 'focus': slot(True)}
    for key,image in ui.items():
        texture('gui','sloth_'+key,image)
    preview(ui, skills)


if __name__ == '__main__':
    build()
