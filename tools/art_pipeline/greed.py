"""Gilded bronze, obsidian, cold glass and red sealing wax. Draw at in-game resolution."""
from PIL import Image, ImageDraw, ImageColor, ImageFont
from .common import ASSETS, PREVIEWS, read_json, save_png, write_json
from .envy import paper, cut
from .gothic import frame, bezel, gauge, plaque, rim
from .pixel_art import gem, DEEP, JADE, MINT
from .preview_renderer import sheet

INK, SHADE, LO, BRASS, GOLD, HI = '#0E0B0A', '#30202A', '#58400A', '#B57522', '#EDBF38', '#FFF6B0'
WAX, RUBY = '#9B1D2C', '#FF6A5A'
GILT, RED = (LO, GOLD, HI), ('#551327', WAX, RUBY)


def reaper():
    im, d = paper()
    # A wrapped haft with brass ferrules and a forked heel.
    for j, ink in enumerate((LO, BRASS, HI, '#884438', WAX)):
        d.line((2+j, 28, 22+j, 8), ink)
    d.line((4,27,23,8), '#965639', 3)
    d.line((3,27,22,8), GOLD)
    for i in range(5, 22, 4):
        d.line((i-1, 29-i, i+2, 32-i), SHADE)
        d.line((i, 28-i, i+3, 31-i), HI)
    d.line((5,27,22,10), BRASS)
    gem(d, 4, 27, 3, GILT)
    gem(d, 4, 27, 1, RED)
    # Back spike, stepped crescent and dark fuller.
    d.polygon([(21,7),(29,2),(27,8),(30,13),(23,11),(20,17),(17,12)], LO)
    d.line([(21,7),(29,2),(26,8),(30,13)], GOLD)
    d.polygon([(1,19),(3,11),(8,5),(14,2),(21,3),(25,7),(20,10),(11,9),(6,12)], BRASS)
    d.polygon([(2,17),(4,10),(9,5),(16,3),(22,4),(19,7),(12,7),(6,10)], GOLD)
    d.line([(1,19),(3,11),(8,5),(14,2),(20,3)], HI)
    d.line([(4,12),(9,8),(15,6),(20,7)], LO)
    d.line([(2,18),(6,12),(11,9),(19,10)], HI)
    d.line([(13,4),(11,7),(14,7),(12,9)], SHADE)
    d.polygon([(21,10),(25,13),(26,20),(23,17),(24,23),(21,20),(22,15),(19,12)], WAX)
    d.line([(21,11),(23,15),(22,19)], RUBY)
    gem(d, 22, 8, 5, GILT)
    gem(d, 22, 8, 3, RED)
    d.point((21,7), HI)
    return cut(im)


def monocle():
    im, d = paper()
    d.line([(7,19),(6,24),(10,28),(17,29),(24,26),(26,18),(29,14)], BRASS, 2)
    for x, y in ((6,23),(8,26),(11,28),(15,29),(19,28),(23,26),(25,23),(26,19),(28,16)):
        d.ellipse((x-1,y-1,x+1,y+1), INK, GOLD)
        d.point((x-1,y-1), HI)
    gem(d, 28, 12, 2, RED)
    for i, ink in enumerate((LO, GOLD, BRASS, INK, '#243549')):
        box = (2+i,2+i,23-i,23-i)
        d.ellipse(box, ink)
        if i < 4: rim(d,box,GILT)
    d.polygon([(6,14),(9,9),(14,6),(18,8),(19,11),(10,19),(7,17)], '#5D91A8')
    d.line((7,14,14,7), '#BEEBF7', 2)
    d.line((9,17,17,9), HI)
    d.line([(12,19),(17,17),(19,13)], '#93BFCA')
    gem(d, 21, 20, 4, GILT)
    gem(d, 21, 20, 2, RED)
    for x,y in ((5,6),(19,5),(4,18)): gem(d,x,y,2,GILT)
    return cut(im)


def authority():
    im, d = paper()
    for side in (-1,1):
        x = lambda a: 15 + (side>0) + a*side
        for i in range(3):
            y = 6 + 5*i
            pts = [(x(3),y+4),(x(9),y),(x(14-i),y-3),(x(11-i),y+3),(x(5),y+7)]
            d.polygon(pts, BRASS)
            d.line(pts[:3], HI)
            d.line(pts[2:], LO)
            d.line((x(5),y+4,x(11-i),y), GOLD)
        d.polygon([(x(2),17),(x(6),17),(x(9),28),(x(5),26),(x(3),30)], WAX)
        d.line((x(6),21,x(7),26), RUBY)
    for i, ink in enumerate((INK, BRASS, GOLD, LO, WAX, '#671228')):
        d.ellipse((6+i,6+i,25-i,25-i), ink)
    d.arc((7,7,24,24),155,286,HI)
    d.line((15,10,15,21), GOLD, 2)
    d.line([(10,14),(15,12),(21,14)], HI)
    for x in (10,21):
        d.line([(x-2,17),(x,14),(x+2,17)], GOLD)
        d.line((x-2,17,x+2,17), HI)
        d.line((x-1,18,x+1,18), BRASS)
    gem(d, 15, 6, 4, GILT)
    gem(d, 15, 6, 2, RED)
    gem(d, 15, 23, 3, GILT)
    return cut(im)


def glyph(name):
    im, d = paper(16)
    def coin(x, y, r=3):
        box = (x-r,y-r,x+r,y+r)
        d.ellipse(box, BRASS, LO)
        d.arc(box, 130, 315, HI)
        d.ellipse((x-r+1,y-r+1,x+r-1,y+r-1), GOLD)
        d.line((x,y-r+2,x,y+r-2), LO)
    def ingot(x,y):
        d.polygon([(x,y),(x+2,y-3),(x+6,y-3),(x+8,y),(x+6,y+1),(x+1,y+1)], BRASS)
        d.line((x+2,y-3,x+6,y-3),HI)
        d.line((x+1,y-1,x+5,y-1),GOLD)
    if name == 'greed_coin':
        coin(7,7,6)
        d.ellipse((3,3,11,11), BRASS, LO)
        gem(d,7,7,4,GILT)
        gem(d,7,7,2,RED)
        d.line((4,3,6,2), HI)
    elif name == 'greed_core':
        for side in (-1,1):
            x = lambda a: 7+side*a+int(side>0)
            d.polygon([(x(1),5),(x(6),2),(x(4),7),(x(6),8),(x(1),13)], BRASS)
            d.line([(x(1),5),(x(6),2),(x(4),7)],GOLD)
            d.line([(x(6),8),(x(2),12)],HI)
        d.polygon([(7,1),(11,7),(7,14),(4,7)], WAX, '#591223')
        d.line([(5,7),(7,2),(9,7),(7,12)], RUBY)
        d.line((7,4,7,9),HI)
        d.point((6,6), '#FFFFFF')
    elif name == 'greed_awakening':
        d.line((7,1,7,13), BRASS, 2)
        d.line((5,13,10,13), GOLD)
        d.line([(2,5),(7,3),(13,5)], HI)
        for x in (3,12):
            d.line([(x-2,10),(x,5),(x+2,10)], GOLD)
            d.pieslice((x-2,8,x+2,12),0,180,BRASS)
            d.line((x-2,10,x+2,10),HI)
        gem(d,7,4,2,RED)
    elif name == 'treasure_sense':
        d.line((9,9,13,13),BRASS,3)
        d.line((9,9,13,13),HI)
        d.ellipse((1,1,11,11), '#31455E', GOLD, 2)
        d.arc((1,1,11,11),150,275,HI)
        gem(d,6,6,3,GILT)
    elif name == 'plunder_hand':
        coin(10,4,4)
        d.polygon([(2,8),(4,7),(7,10),(11,9),(13,7),(14,9),(10,13),(4,13)], BRASS)
        d.line([(2,8),(5,7),(8,10),(11,9),(14,7)], HI)
        d.line((5,11,10,11),GOLD)
        d.line((1,9,3,14),WAX,3)
    elif name == 'bountiful_reap':
        d.line((2,13,12,3), BRASS, 2)
        d.line((2,12,12,2), HI)
        d.polygon([(1,8),(3,3),(8,1),(13,3),(11,5),(5,4)], GOLD)
        d.line([(1,8),(3,3),(8,1)],HI)
        gem(d,11,4,2,RED)
        coin(11,11,3)
    elif name == 'walking_vault':
        for x in (4,10):
            d.line([(x,9),(x+1,12),(x-1,14)],GOLD,2)
        d.rounded_rectangle((1,2,14,10),2,SHADE,GOLD)
        d.line((2,5,13,5),HI)
        for x in (3,12): d.line((x,3,x,9),BRASS)
        gem(d,7,6,3,RED)
    elif name == 'midas_touch':
        d.polygon([(1,11),(3,8),(5,9),(10,4),(11,5),(8,9),(11,10),(7,14),(4,14)],BRASS)
        d.line([(1,11),(3,8),(5,9),(10,4)],HI)
        d.line((5,11,10,6),GOLD,2)
        for x,y in ((11,3),(5,3),(13,9)): gem(d,x,y,2 if x==11 else 1,GILT)
        d.line((1,12,4,14),WAX,2)
    elif name == 'greedy_excavation':
        d.line((2,13,12,3),BRASS,2)
        d.line((2,12,11,3),GOLD)
        d.line([(3,2),(8,2),(12,6),(13,10)],BRASS,3)
        d.line([(3,1),(8,1),(13,6),(14,10)],HI)
        gem(d,10,4,2,RED)
        gem(d,10,12,2,GILT)
    elif name == 'secret_stash':
        d.polygon([(2,12),(4,7),(6,5),(4,2),(11,2),(10,5),(14,10),(12,14),(4,14)],BRASS,GOLD)
        d.line((5,5,11,5),WAX,2)
        d.line((5,1,9,1),HI)
        gem(d,8,10,3,RED)
        d.line((7,9,8,9),HI)
    elif name == 'hoard_vortex':
        for i in range(3):
            box=(1+i*2,1+i*2,14-i*2,14-i*2)
            d.arc(box, 125+i*100, 405+i*100, (GOLD,BRASS,HI)[i], 2)
        gem(d,3,4,2,GILT)
        gem(d,12,11,2,RED)
    elif name == 'scrap_alchemy':
        d.polygon([(1,6),(3,3),(5,8),(8,1),(9,6),(12,4),(14,10),(9,13),(4,12)],WAX)
        d.line([(4,10),(7,6),(9,10),(12,8)],RUBY,2)
        ingot(3,13)
        d.point((10,2),HI)
    elif name == 'merchant_tycoon':
        for x,y in ((1,12),(6,12),(4,8)): ingot(x,y)
        d.line([(1,6),(5,2),(9,4),(13,1)],GOLD)
        d.line((10,1,13,1),HI)
        d.line((13,1,13,4),HI)
    elif name == 'golden_sovereignty':
        d.polygon([(1,3),(5,7),(7,1),(10,7),(14,3),(12,12),(3,12)],BRASS,GOLD)
        d.line([(1,3),(5,7),(7,1),(10,7),(14,3)],HI)
        d.line((3,13,12,13),HI)
        gem(d,7,9,3,RED)
        d.point((7,8),HI)
    else:
        raise ValueError(name)
    return cut(im)


def gild(im):
    palette = dict(zip(map(ImageColor.getrgb,(DEEP,JADE,MINT)),map(ImageColor.getrgb,GILT)))
    for y in range(im.height):
        for x in range(im.width):
            c = im.getpixel((x,y))
            if c[:3] in palette: im.putpixel((x,y), (*palette[c[:3]],c[3]))
    return im


def panel():
    im = gild(frame(320,228,GILT))
    d = ImageDraw.Draw(im)
    for x in (174,178):
        d.line((x,4,x,223),LO,2)
        d.line((x,7,x,220),BRASS)
    for y in (10,130,216):
        gem(d,176,y,5,GILT)
        gem(d,176,y,3,RED)
    for row in range(10):
        y = 20 + 18*row + (18 if row>=6 else 0) + (4 if row==9 else 0)
        for col in range(9):
            x = 8 + 18*col
            d.rectangle((x,y,x+17,y+17), '#191519' if row<6 else '#141B24', INK)
            d.line([(x,y+17),(x+17,y+17),(x+17,y)], '#93632A' if row<6 else '#505158')
            d.point((x+1,y+1), BRASS if row<6 else '#827D75')
    for y in range(47,174,25):
        d.line((187,y,307,y), LO)
        d.line((213,y,279,y), BRASS)
        for x in (186,308): gem(d,x,y,2,GILT)
    return im


def slash():
    # Unwrapped from the cutting edge (row 0), over the ridge (8) to the trailing edge (31).
    skin = Image.new('RGBA', (128, 32))
    for x in range(128):
        u = (x + .5) / 64 - 1
        for y in range(32):
            glow = max(0, 1 - abs(y - 6) / 18)
            a = min(255, round(320 * glow ** 1.6))
            if y < 2: rgb = (100, 46, 48)
            elif y <= 4: rgb = (255, 206, 64)
            elif y <= 9: rgb = (255, 251, 212 - int(60 * u))
            elif y <= 11: rgb = (255, 193, 40)
            else: rgb = (217, 119 - y * 2, 32 + y)
            # Thin, broken gold filaments peeling away behind the white core.
            if y == 15 + round(3 * abs(u)) and .12 < abs(u) < .97:
                rgb, a = (255, 214, 78), 225
            if y == 19 + round(9 * u*u) and .33 < abs(u) < .88:
                rgb, a = (255, 165, 33), round(190 * (1 - abs(u)))
            if a: skin.putpixel((x, y), (*rgb, a))
    d = ImageDraw.Draw(skin)
    for x in (17, 38, 89, 110):
        d.line([(x-6, 8), (x, 12), (x+6, 8)], '#FFFABA', 1)
        d.line([(x, 5), (x, 15)], '#FFFEE8')
    for radius, color in [(5, HI), (4, BRASS), (3, WAX), (2, RUBY), (1, HI)]:
        d.polygon([(64-radius*2, 11), (64, 11-radius), (64+radius*2, 11), (64, 11+radius)], color)
    save_png(skin, ASSETS/'textures/entity/gilded_slash.png')

    # Orthographic samples of the renderer bevel: top, caster side and last metre.
    board = Image.new('RGBA', (800, 490), '#0D141E')
    pen = ImageDraw.Draw(board)
    for row, angle, progress, label in [(42, 1, .1, "LAUNCH  /  TOP"), (245, .27, .65, "FLIGHT  /  CASTER"),
                                         (390, .27, .875, "FADE  /  CASTER")]:
        pen.text((20, row-24), label, HI)
        fade = min(1, (1 - progress) * 4)
        width = round((3 + progress) * 184)
        for i in range(width):
            x = (i + .5) * 2 / width - 1
            taper = 1 - x*x
            left = (800 - width)//2 + i
            for y in range(32):
                def project(v):
                    h = .15 * min(4*v, (1-v)/.75) * taper * fade
                    return row + round(184 * (angle*(.65*x*x + v*.95*taper) - (1-angle**2)**.5*h))
                a, b = project(y/32), project((y+1)/32)
                if b <= a: continue
                r, g, blue, opacity = skin.getpixel((int((x+1)*64), y))
                for j in range(a, b):
                    board.putpixel((left,j), tuple(round(bg + (c-bg)*opacity/255*fade)
                        for bg,c in zip((13,20,30), (r,g,blue))) + (255,))
    save_png(board, PREVIEWS/'gilded_slash.png')


def build():
    slash()
    def texture(folder, name, image):
        path = ASSETS/'textures'/folder/(name+'.png')
        save_png(image, path)
        return path

    gear = {'gilded_reaper': reaper(), 'gilded_monocle': monocle(), 'mark_of_greed': authority(),
            'greed_coin': glyph('greed_coin'), 'greed_core': glyph('greed_core')}
    for key in gear:
        parent = 'handheld' if key == 'gilded_reaper' else 'generated'
        write_json(ASSETS/'models/item'/f'{key}.json', {'parent':'minecraft:item/'+parent,
                   'textures': {'layer0':'sincrown:item/'+key}})
    sheet([texture('item',k,v) for k,v in gear.items()], PREVIEWS/'greed_gear.png', 5)
    nodes = read_json(ASSETS.parents[1]/'data/sincrown/skill_trees/greed.json')['nodes']
    sheet([texture('skill',n['id'],glyph(n['id'])) for n in nodes], PREVIEWS/'greed_skills.png',4)
    closed = Image.new('RGBA',(162,54))
    d = ImageDraw.Draw(closed)
    for x in range(0,162,18):
        for y in range(0,54,18):
            d.rectangle((x,y,x+17,y+17), '#2D151ADC', '#603038')
            d.arc((x+6,y+4,x+11,y+10),180,360,'#91524A')
            d.rectangle((x+5,y+7,x+12,y+12), '#58282D', '#91524A')
            d.line((x+8,y+9,x+8,y+10),INK)
    flow = Image.new('RGBA',(100,4))
    d = ImageDraw.Draw(flow)
    for x in range(100):
        for y,c in enumerate((HI,GOLD,BRASS,LO) if x<85 else ('#FFD5A2',RUBY,WAX,'#570E1C')):
            d.point((x,y), c if x%10 != 9 else SHADE)
    fever = Image.new('RGBA',(116,10))
    d = ImageDraw.Draw(fever)
    d.polygon([(0,4),(9,1),(106,1),(115,4),(106,8),(9,8)],INK,BRASS)
    for x in (4,111): gem(d,x,4,4,GILT if x<10 else RED)
    ui = {'vault':panel(),'closed':closed,'button':plaque(70,18),'step':plaque(20,16),
          'karma':gild(gauge()),'title':plaque(110,16),
          'learned':gild(bezel('learned')), 'fever_frame':fever, 'fever':flow}
    for k,v in ui.items(): texture('gui','greed_'+k,v)
    board = Image.new('RGBA',(464,244),'#0C1118')
    board.alpha_composite(ui['vault'], (6,8))
    board.alpha_composite(closed,(14,82))
    for x,y,w,label in [(268,53+i*25,20,'+1') for i in range(5)] + [(290,53+i*25,20,'+5') for i in range(5)] + [(184,180,126,'Reset'), (184,199,67,'Refine'), (253,199,57,'Auto')]:
        board.alpha_composite(ui['step' if w == 20 else 'button'].resize((w,16), Image.Resampling.NEAREST), (x+6,y+8))
        ImageDraw.Draw(board).text((x+6+w//2,y+16),label,HI,font=ImageFont.load_default(9),anchor='mm')
    for k,x,y in [('title',340,15),('karma',335,29),('fever_frame',337,82),('fever',345,85)]:
        board.alpha_composite(ui[k],(x,y))
    for n in nodes:
        if 'slot' in n:
            x = 339 + 29*(n['slot']-1)
            board.alpha_composite(ui['learned'].resize((26,26),Image.Resampling.NEAREST),(x,46))
            board.alpha_composite(glyph(n['id']),(x+5,51))
    for i,im in enumerate(gear.values()):
        board.alpha_composite(im.resize((16,16), Image.Resampling.NEAREST), (15+18*i,29))
    d = ImageDraw.Draw(board)
    def label(x,y,t,c=HI):
        d.text((x+6,y+8),t,c,font=ImageFont.load_default(9),anchor='mm')
    label(89,12,'Golden Vault')
    label(89,137,'Lower rows: withdraw only')
    label(247,12,'Value  9,741  /  9,741')
    label(247,25,'Next tier: 10,240',GOLD)
    label(247,38,'15 used    4 free')
    for i, title in enumerate(('Might','Life','Guard','Haste','Mining')):
        label(224,55+25*i,title+'   3/3',GOLD)
        label(224,65+25*i,('+1.8 ATK','+6 HP','+3 / +0.75','+9% / +6%','+24% / +1.2')[i])
    label(389,15,'Karma  640   III')
    save_png(board.resize((1392,732),Image.Resampling.NEAREST), PREVIEWS/'greed_ui.png')
