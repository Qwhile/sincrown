"""Blood furnace: stepped basalt, heat-tinted iron and a white-hot fault line."""
from PIL import Image, ImageColor, ImageDraw, ImageFont
from .common import ASSETS, PREVIEWS, read_json, save_png, write_json
from .envy import paper
from .gothic import bezel, gauge, plaque, BRASS, GREEN
from .pixel_art import outline
from .preview_renderer import sheet

INK, ROCK, IRON, VIOLET = '#0E090A', '#241719', '#524245', '#3B1829'
LAVA, RED, ASH, WHITE = '#61131A', '#E34238', '#FFC7B2', '#FFF2CC'
STEEL, EDGE, HOT = '#8D7170', '#D6AF9B', '#FF7746'


def finish(im):
    out = outline(im, INK)
    out.paste((0,0,0,0), (0,0,*im.size), out.getchannel('A').point(lambda a: 255-a))
    return out


def coal(d, x, y, r):
    for i, ink in enumerate((INK, RED, HOT, ASH, WHITE)):
        k = r-i
        if k <= 0: break
        d.polygon([(x,y-k),(x+k,y),(x,y+k),(x-k,y)], ink)
    d.line((x,y-r+1,x-r+1,y), ASH)
    d.point((x,y-1), WHITE)


def axe():
    im,d = paper()
    # The long lower prong leaves a triangle of air between blade and grip.
    d.line((4,27,26,5), VIOLET, 4)
    d.line((3,27,25,5), EDGE)
    d.line((4,27,26,5), STEEL, 2)
    d.line((5,27,27,5), LAVA)
    for x in range(5,20,3):
        d.line((x-1,30-x,x+1,32-x), ROCK)
        d.line((x-1,29-x,x+1,31-x), RED)
    coal(d,4,27,3)
    d.polygon([(18,9),(24,2),(28,2),(25,7),(30,14),(27,13),(27,17),(21,13)], IRON)
    d.line([(19,8),(25,2),(28,2)], EDGE)
    d.line([(24,9),(28,13),(27,13),(27,16)], RED)
    d.polygon([(2,17),(2,9),(6,4),(12,2),(18,1),(22,9),(12,10),(7,15),(5,12)], LAVA)
    d.polygon([(4,11),(7,5),(16,2),(21,8),(13,9),(8,12),(9,9)], IRON)
    d.polygon([(9,7),(14,4),(19,8),(13,8),(9,11),(11,7)],ROCK)
    d.line([(2,17),(2,9),(6,4),(12,2),(18,1)],RED,3)
    d.line([(2,17),(2,9),(6,4),(12,2),(18,1)],ASH)
    d.line([(3,9),(7,4),(12,3)],WHITE)
    d.line([(5,13),(8,8),(7,8),(10,5),(14,6),(13,3)],HOT)
    d.line([(7,15),(12,10),(17,10)],RED)
    d.line([(13,8),(16,8),(18,6)],EDGE)
    d.polygon([(16,5),(22,6),(25,11),(19,14),(16,11)], VIOLET, STEEL)
    coal(d,21,9,4)
    d.line((20,13,16,17), HOT)
    d.line((21,14,18,18), RED)
    return finish(im)


def cuff():
    im,d = paper()
    for i in reversed(range(3)):
        y = 2+7*i
        x = 4+2*i
        r = 31-x
        d.polygon([(x,y+1),(15,y+4),(r,y),(r-1,y+9),(16,y+14),(x+1,y+10)], ROCK, STEEL)
        d.polygon([(x+1,y+2),(15,y+6),(15,y+12),(x+2,y+8)], IRON)
        d.polygon([(16,y+6),(r-1,y+2),(r-2,y+7),(16,y+12)], VIOLET)
        d.line([(x,y+1),(15,y+5),(r,y+1)], EDGE, 2)
        d.line([(x,y+1),(15,y+5)], WHITE)
        d.line([(x+2,y+7),(15,y+12),(r-2,y+7)], RED)
        for a in (x+3,r-3):
            d.rectangle((a-1,y+4,a+1,y+6),INK)
            d.point((a-1,y+4),WHITE)
            d.point((a,y+5),STEEL)
    d.polygon([(15,3),(22,12),(16,25),(9,13)],ROCK,EDGE)
    d.polygon([(15,5),(20,13),(16,23),(11,13)],LAVA,RED)
    d.polygon([(15,8),(18,14),(15,20),(13,13)],HOT,ASH)
    d.line((15,10,15,16),WHITE,2)
    return finish(im)


def sigil():
    im,d = paper()
    for side in (-1,1):
        x = lambda a: 15 + (side>0) + side*a
        for i in range(2):
            a = 14-4*i
            y = 2+2*i
            path = [(x(a),y),(x(a-1),y+9),(x(4),18),(x(1),15),(x(a-4),y+7)]
            d.polygon(path, IRON, LAVA)
            d.line(path[:3], RED, 2)
            d.line(path[:3], ASH if side<0 else HOT)
            d.line(path[3:], STEEL)
        d.polygon([(x(1),15),(x(12),14),(x(8),21),(x(10),24),(x(3),26),(x(0),30)],VIOLET,RED)
        d.line([(x(10),16),(x(6),21),(x(8),23),(x(3),24)],EDGE)
        d.line([(x(5),25),(x(3),27),(x(0),29)],HOT)
    d.polygon([(15,4),(20,13),(24,14),(16,26),(8,14),(12,13)],INK,STEEL)
    d.polygon([(15,6),(19,14),(21,12),(20,18),(16,23),(11,17),(10,11),(14,14)],RED)
    d.polygon([(16,10),(16,15),(19,14),(15,21),(13,17)],ASH)
    d.line((16,14,15,18),WHITE)
    coal(d,15,3,2)
    return finish(im)


def heart(d,x,y,r):
    pts = [(x,y-r//2),(x-r//2,y-r),(x-r,y-r//2),(x-r,y),(x,y+r),
           (x+r,y),(x+r,y-r//2),(x+r//2,y-r),(x,y-r//2)]
    d.polygon(pts,LAVA,RED)
    d.line(pts[:4],ASH)
    d.line([(x-1,y-r//2+1),(x-2,y),(x+1,y),(x,y+r-1)],HOT)
    d.line((x-r+1,y-r//2,x-r//2,y-r+1),WHITE)


def glyph(name):
    im,d = paper(16)
    if name == 'blood_cinder':
        d.polygon([(2,9),(5,5),(11,4),(14,8),(10,13),(4,13)],IRON,STEEL)
        d.polygon([(3,9),(8,7),(13,8),(10,13),(5,12)],VIOLET,LAVA)
        d.line([(6,5),(8,8),(5,12)],RED,2)
        d.line([(7,5),(8,8),(12,9),(10,12)],HOT)
        d.line((4,7,6,5),ASH)
        d.line((7,7,8,8),WHITE)
        d.line((10,2,9,3),HOT)
        d.point((4,2),ASH)
    elif name == 'wrath_core':
        d.polygon([(7,1),(13,4),(14,10),(8,14),(2,11),(1,5)],VIOLET,STEEL)
        d.line([(2,9),(2,5),(7,1),(12,4)],EDGE)
        d.line([(3,12),(1,5),(7,8),(14,5),(12,11)],RED)
        coal(d,7,8,5)
        d.line([(7,4),(6,8),(9,7),(7,12)],WHITE)
    elif name == 'wrath_awakening':
        heart(d,7,8,6)
        d.line([(9,1),(6,7),(9,6),(6,13)],WHITE)
    elif name == 'blood_furnace':
        d.polygon([(2,2),(13,2),(11,5),(14,12),(11,14),(4,14),(1,12),(4,5)],IRON,STEEL)
        d.line((2,2,12,2),ASH)
        d.line((4,5,11,5),RED)
        d.polygon([(4,12),(4,9),(7,6),(11,9),(11,12)],LAVA,HOT)
        for x in (6,8,10): d.line((x,9,x,12),WHITE)
    elif name == 'blood_cleave':
        d.polygon([(1,14),(1,9),(3,5),(7,2),(14,1),(9,4),(5,8)],RED)
        d.line([(1,14),(1,9),(3,5),(7,2),(14,1)],WHITE)
        d.line([(4,14),(7,8),(13,5)],HOT)
        d.line([(9,13),(12,10),(14,10)],ASH)
        d.point((11,7),WHITE)
    elif name == 'hemorrhage_edge':
        d.polygon([(2,10),(8,2),(12,1),(10,6),(4,12)],IRON,EDGE)
        d.line((3,11,11,3),RED,2)
        d.line((1,8,7,14),ASH,2)
        d.line((2,13,5,10),STEEL)
        d.polygon([(12,7),(14,12),(12,14),(10,12)],RED,HOT)
        d.point((11,11),WHITE)
    elif name == 'execution_verdict':
        for i in (0,1):
            x=lambda a: 15-a if i else a
            d.line((x(3),2,x(12),13),STEEL,3)
            d.line((x(3),1,x(11),11),ASH)
            d.line((x(8),12,x(13),8),RED,2)
        coal(d,7,6,3)
    elif name == 'fissure_leap':
        d.line([(2,10),(7,2),(13,10)],RED,3)
        d.line([(1,9),(7,1),(14,9)],ASH)
        d.line((7,5,7,12),HOT,2)
        d.line([(1,12),(4,14),(8,12),(11,14),(14,12)],EDGE)
        d.line((7,4,7,9),WHITE)
    elif name == 'scorch_trail':
        for x,y in ((4,10),(11,6)):
            d.polygon([(x-2,y-2),(x,y-5),(x+2,y-3),(x+2,y),(x-1,y+1)],RED,HOT)
            d.line((x-1,y-2,x,y-4),WHITE)
            d.line((x-1,y+3,x+1,y+3),ASH,2)
        d.point((11,13),RED)
    elif name == 'relentless_fury':
        for x in (2,6,10):
            d.polygon([(x-1,14),(x,6),(x+4,1),(x+2,9)],LAVA,RED)
            d.line([(x-1,12),(x+1,6),(x+4,1)],ASH)
    elif name == 'crimson_roar':
        d.polygon([(1,5),(14,5),(10,9),(6,9)],IRON,ASH)
        d.line((7,8,7,12),STEEL,4)
        d.line((3,13,11,13),HOT,2)
        for a,b in ((1,4),(7,7),(14,11)): d.line((a,1,b,3),RED,2)
        d.line((7,1,7,3),WHITE)
    elif name == 'undying_ember':
        d.polygon([(1,3),(7,1),(14,3),(13,9),(7,14),(2,9)],IRON,EDGE)
        d.polygon([(3,5),(7,3),(12,5),(11,9),(7,12),(4,9)],VIOLET,RED)
        d.line((7,5,7,10),ASH,2)
        d.line((5,7,10,7),WHITE,2)
    elif name == 'blood_oath':
        for x,y,c in ((1,2,HOT),(6,6,ASH)):
            d.rounded_rectangle((x,y,x+8,y+7),3,None,c,2)
        d.line((5,5,11,11),RED,2)
        d.line((5,6,9,10),WHITE)
    elif name == 'cataclysm_incarnate':
        d.polygon([(1,1),(5,6),(7,1),(10,6),(14,1),(13,8),(8,14),(2,8)],LAVA,RED)
        d.line([(1,2),(4,7),(7,4),(11,7),(14,2)],ASH)
        d.line([(4,9),(7,12),(11,9)],HOT)
        coal(d,7,8,3)
    else:
        raise ValueError(name)
    return finish(im)


def heat(im):
    pairs = zip((*BRASS,*GREEN,'#A67A41','#0C111A'),(LAVA,RED,ASH,LAVA,RED,ASH,STEEL,ROCK))
    palette = {ImageColor.getrgb(a):ImageColor.getrgb(b) for a,b in pairs}
    for y in range(im.height):
        for x in range(im.width):
            c = im.getpixel((x,y))
            if c[:3] in palette: im.putpixel((x,y), (*palette[c[:3]],c[3]))
    return im


def panels():
    core,d = paper(28)
    for x in (4,10,16):
        d.polygon([(x,14),(x+1,5),(x+4,9),(x+6,1),(x+9,13)],RED)
        d.line([(x+3,11),(x+5,9),(x+6,3)],HOT)
    heart(d,13,16,10)
    d.line([(3,15),(6,20),(11,24),(16,24),(21,19),(24,13)],STEEL,2)
    d.line([(13,10),(10,17),(15,15),(12,23)],WHITE,2)
    plate = Image.new('RGBA',(116,32))
    d = ImageDraw.Draw(plate)
    d.polygon([(1,8),(8,1),(107,1),(115,9),(115,23),(107,30),(8,30),(1,23)],INK,IRON)
    d.line([(2,10),(9,2),(100,2)],STEEL)
    d.line([(114,21),(106,29),(25,29)],LAVA)
    d.line((32,16,112,16),VIOLET)
    for x in (34,111): coal(d,x,16,2)
    flow = Image.new('RGBA',(98,4))
    d = ImageDraw.Draw(flow)
    for x in range(98):
        for y,c in enumerate((ASH,HOT,RED,LAVA)):
            d.point((x,y), c if (x+y//2)%14!=13 else VIOLET)
    return {'title':heat(plaque(110,16)),'karma':heat(gauge()),'learned':heat(bezel('learned')),
            'flow':flow,'heart':finish(core),'plate':plate}


def build():
    def texture(folder,key,image):
        path = ASSETS/'textures'/folder/(key+'.png')
        save_png(image,path)
        return path
    gear = {'cinder_greataxe': axe(), 'cinder_vambrace': cuff(), 'mark_of_wrath': sigil(),
            'blood_cinder': glyph('blood_cinder'), 'wrath_core': glyph('wrath_core')}
    for key in gear:
        kind = 'handheld' if key=='cinder_greataxe' else 'generated'
        write_json(ASSETS/'models/item'/f'{key}.json',{'parent':'minecraft:item/'+kind,
                   'textures':{'layer0':'sincrown:item/'+key}})
    sheet([texture('item',k,v) for k,v in gear.items()],PREVIEWS/'wrath_gear.png',5)
    nodes = read_json(ASSETS.parents[1]/'data/sincrown/skill_trees/wrath.json')['nodes']
    sheet([texture('skill',n['id'],glyph(n['id'])) for n in nodes],PREVIEWS/'wrath_skills.png',4)
    ui = panels()
    for k,v in ui.items(): texture('gui','wrath_'+k,v)
    board = Image.new('RGBA',(132,139),'#17131B')
    labels = []
    def label(x,y,text,c=ASH):
        labels.append((x,y,text,c))
    for key,x,y in [('title',11,3),('karma',6,15),('plate',8,68),('heart',10,70)]:
        board.alpha_composite(ui[key],(x,y))
    board.alpha_composite(ui['flow'].crop((0,0,72,4)),(17,20))
    for n in nodes:
        if 'slot' in n:
            x = 10 + 29*(n['slot']-1)
            board.alpha_composite(ui['learned'].resize((26,26),Image.Resampling.NEAREST),(x,30))
            board.alpha_composite(glyph(n['id']).resize((14,14),Image.Resampling.NEAREST),(x+6,36))
            label(x+13,60,'RVZB'[n['slot']-1],WHITE)
    label(66,11,'Karma 810   III')
    label(79,78,'+60%  /  -45%',WHITE)
    label(79,89,'Ward 8   Fury 2')
    label(66,106,'Blood Boil   4s')
    label(66,117,'Anvil   1s')
    label(66,128,'Undying   32s')
    preview = board.resize((528,556),Image.Resampling.NEAREST)
    d = ImageDraw.Draw(preview)
    for x,y,text,c in labels:
        d.text((4*x,4*y),text,c,font=ImageFont.load_default(32),anchor='mm')
    save_png(preview,PREVIEWS/'wrath_ui.png')
