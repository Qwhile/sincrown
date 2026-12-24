"""Amber enamel, charred bone and honey glass."""
from math import cos, sin, tau
from PIL import Image, ImageDraw
from .common import ASSETS, PREVIEWS, read_json, write_json, save_png
from .pixel_art import outline
from .preview_renderer import sheet

INK, SHADE, CARAMEL, GOLD, BONE, LIGHT = '#1A110B', '#32192A', '#51250C', '#E88530', '#FFDE99', '#FFF0B5'


def maw(d, x, y, r):
    d.ellipse((x-r,y-r,x+r,y+r), CARAMEL, GOLD)
    d.ellipse((x-r+2,y-r+2,x+r-2,y+r-2), INK, SHADE)
    for i in range(10):
        a = tau*i/10
        def pt(t, length): return round(x+cos(t)*length), round(y+sin(t)*length)
        d.polygon([pt(a-.18,r-1), pt(a+.18,r-1), pt(a+.3,r*.49)], LIGHT if i>=5 else BONE)
    d.arc((x-r,y-r,x+r,y+r),188,277,LIGHT)


def gear(key):
    im = Image.new('RGBA',(32,32))
    d = ImageDraw.Draw(im)
    if key == 'maw_cleaver':
        d.line((3,28,20,11), SHADE,5)
        d.line((2,27,19,10), GOLD,2)
        for i in range(4): d.line((3+2*i,25-2*i,6+2*i,28-2*i), CARAMEL,2)
        d.polygon([(8,13),(20,2),(28,3),(30,9),(24,18),(18,23),(12,21)],CARAMEL,GOLD)
        d.polygon([(10,13),(21,3),(27,4),(25,11),(16,18)],SHADE)
        d.line([(10,13),(21,3),(27,4)],LIGHT)
        for x,y in [(27,8),(25,12),(22,16),(18,19),(14,20)]:
            d.polygon([(x-2,y-1),(x+1,y),(x-1,y+5)],BONE)
            d.point((x-1,y),LIGHT)
        maw(d,16,12,5)
    elif key == 'bottomless_maw':
        d.arc((6,1,25,24),180,359,CARAMEL,4)
        d.arc((6,1,25,24),180,305,BONE)
        d.polygon([(4,8),(27,8),(24,13),(29,20),(25,28),(15,30),(6,27),(2,21),(7,13)],SHADE,GOLD)
        for i in range(3): d.line((6+i,9+i,26-i,9+i),[LIGHT,GOLD,CARAMEL][i])
        maw(d,15,20,8)
        for x in (4,24): d.polygon([(x,14),(x+3,16),(x+1,23)],BONE,GOLD)
    else:
        for x in (2,19):
            d.polygon([(x,4),(x+10,11),(x+9,21),(x+5,24)],CARAMEL,GOLD)
        maw(d,15,15,11)
        d.polygon([(12,14),(16,8),(19,15),(15,20)],GOLD,BONE)
        d.line((14,14,16,11),LIGHT)
        d.polygon([(11,24),(19,24),(15,30)],GOLD,BONE)
    return outline(im,INK)


def glyph(key):
    im = Image.new('RGBA',(16,16))
    d = ImageDraw.Draw(im)
    if key in ('gluttony_core','eclipse_maw','gluttony_awakening'):
        maw(d,7,7,6)
        if key == 'gluttony_core': d.polygon([(7,3),(10,7),(7,12),(4,7)], GOLD, LIGHT)
        if key == 'eclipse_maw': d.line([(1,11),(4,10),(11,6),(14,3)],LIGHT,2)
    elif key == 'amber_marrow':
        d.polygon([(2,10),(6,7),(8,2),(12,1),(14,4),(12,8),(8,10),(6,14),(2,14)],CARAMEL,GOLD)
        d.line([(2,11),(7,7),(9,3),(12,2)],LIGHT)
        d.ellipse((8,2,13,7),GOLD,BONE)
        d.point((10,4),LIGHT)
    elif key == 'feast_cycle':
        for a in (0,180): d.arc((2,2,13,13),a,a+140,GOLD,2)
        d.polygon([(1,5),(5,8),(1,10)],BONE)
        d.polygon([(14,5),(10,8),(14,10)],BONE)
        d.ellipse((6,6,9,9),LIGHT)
    elif key in ('devour_bite','apex_gorge'):
        d.polygon([(1,3),(6,1),(14,3),(5,7),(14,12),(5,14),(1,12)],CARAMEL,GOLD)
        for x in (5,9,12):
            d.polygon([(x-1,3),(x+1,3),(x,7)],LIGHT)
            d.polygon([(x-1,12),(x+1,12),(x,9)],BONE)
        if key == 'apex_gorge': d.line((13,2,4,13),LIGHT,2)
    elif key == 'crushing_bulk':
        d.polygon([(1,4),(7,1),(4,7),(7,8),(4,13),(2,10)],CARAMEL,BONE)
        d.polygon([(11,2),(14,4),(13,11),(7,14),(11,8),(8,6)],SHADE,GOLD)
        d.line([(10,1),(6,7),(9,8),(5,14)],LIGHT)
    elif key == 'titan_stomp':
        d.polygon([(4,1),(10,1),(10,6),(13,8),(13,10),(3,10)], CARAMEL,GOLD)
        d.line((3,9,13,9),BONE,2)
        d.line([(1,10),(5,13),(10,13),(14,10)],GOLD)
        d.line((2,5,2,7),LIGHT)
    elif key in ('iron_stomach','unstoppable_mass'):
        d.polygon([(2,3),(7,1),(13,3),(12,10),(7,14),(3,10)], SHADE,BONE)
        if key == 'iron_stomach': maw(d,7,7,4)
        else:
            for y in (4,7,10): d.line([(4,y),(7,y+2),(11,y)],GOLD,2)
    elif key == 'acid_belch':
        for x,y in [(4,8),(9,5),(12,11)]:
            d.polygon([(x-2,y),(x,y-4),(x+2,y)],GOLD)
            d.ellipse((x-2,y-1,x+2,y+2),GOLD,BONE)
            d.point((x-1,y),LIGHT)
    elif key == 'shared_banquet':
        for x in (4,10): d.ellipse((x-3,6,x+3,12),CARAMEL,GOLD); d.point((x-1,8),LIGHT)
        d.line([(7,7),(6,4),(3,2),(7,3),(8,6),(12,2)],BONE)
    elif key == 'digestive_surge':
        for x in (1,7): d.line([(x,2),(x+6,7),(x,13)],GOLD,3); d.line([(x,2),(x+6,7),(x,13)],LIGHT)
    else: raise ValueError(key)
    return outline(im,INK)


def frame(w,h):
    im = Image.new('RGBA',(w,h)); d=ImageDraw.Draw(im)
    d.rounded_rectangle((1,1,w-2,h-2),5,INK,CARAMEL,2)
    d.line((6,1,w-7,1),GOLD)
    for x in (4,w-5):
        y=h//2
        d.polygon([(x-3,y),(x,y-5),(x+3,y),(x,y+5)],GOLD,BONE)
        d.line((x,y-2,x,y+1),LIGHT)
    return im


def build():
    def texture(folder,key,im):
        path=ASSETS/'textures'/folder/(key+'.png'); save_png(im,path); return path
    images=[]
    for name in ('amber_marrow','gluttony_core','maw_cleaver','bottomless_maw','mark_of_gluttony'):
        images.append(texture('item',name,glyph(name) if len(images)<2 else gear(name)))
        kind='handheld' if name=='maw_cleaver' else 'generated'
        write_json(ASSETS/'models/item'/f'{name}.json',{'parent':'minecraft:item/'+kind,'textures':{'layer0':'sincrown:item/'+name}})
    sheet(images,PREVIEWS/'gluttony_gear.png',5)
    nodes=read_json(ASSETS.parents[1]/'data/sincrown/skill_trees/gluttony.json')['nodes']
    sheet([texture('skill',n['id'],glyph(n['id'])) for n in nodes],PREVIEWS/'gluttony_skills.png',4)
    flow=Image.new('RGBA',(98,4)); d=ImageDraw.Draw(flow)
    for i,c in enumerate((BONE,GOLD,'#BE5A18',CARAMEL)): d.line((0,i,97,i),c)
    for x in range(5,98,10): d.line((x,0,x-2,2),LIGHT)
    title,plate=frame(110,16),frame(116,32)
    ImageDraw.Draw(plate).rectangle((9,14,106,17),SHADE)
    for name,im in [('flow',flow),('title',title),('plate',plate)]: texture('gui','gluttony_'+name,im)
    panel=Image.new('RGBA',(122,54),SHADE); panel.alpha_composite(title,(6,2)); panel.alpha_composite(plate,(3,20))
    panel.alpha_composite(flow.crop((0,0,73,4)),(12,34))
    draw=ImageDraw.Draw(panel)
    for y,text in [(3,'Karma 1100 / IV'),(21,'90/120   + 6'),(40,'2.4x  |  1.0x')]: draw.text((61,y),text,fill=BONE,anchor='mt')
    save_png(panel.resize((732,324),Image.Resampling.NEAREST),PREVIEWS/'gluttony_ui.png')
