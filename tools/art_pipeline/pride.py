"""Broken regalia: cold silver faces, top-left gold light and amethyst cores."""
from PIL import Image, ImageDraw, ImageFilter
from .common import ASSETS, PREVIEWS, ROOT, read_json, save_png

INK, VIOLET, GEM, LIGHT = '#100d21', '#553085', '#b068ff', '#f5deff'
bronze, gold, sun, steel, silver = '#864c42', '#ecac54', '#ffefac', '#6e739f', '#d6edff'


def jewel(d, x, y, r):
    d.polygon([(x-r,y),(x,y-r),(x+r,y),(x,y+r)],VIOLET)
    d.line([(x-r,y),(x,y-r),(x+r-1,y-1)],GEM)
    d.point((x,y-1),LIGHT)


def equipment(blade):
    im = Image.new('RGBA',(32,32))
    d = ImageDraw.Draw(im)
    if blade:
        d.line((3,28,13,18),bronze,4)
        d.line((3,27,12,18),gold)
        for i in range(4,10,2):
            d.line((i,29-i,i+2,31-i),INK)
        d.polygon([(9,18),(19,8),(20,10),(22,5),(30,1),(27,10),(24,10),(24,12),(14,22)],steel)
        d.polygon([(9,18),(19,8),(20,10),(22,5),(30,1),(12,20)],silver)
        d.line((11,20,29,2),LIGHT)
        d.line((13,20,23,10),VIOLET)
        d.line((16,16,22,10),GEM)
        d.line([(18,8),(20,11),(18,12),(21,13)],INK)
        d.line([(20,12),(22,13),(23,12)],sun)
        d.polygon([(3,12),(11,17),(12,13),(14,18),(19,19),(15,20),(20,28),(12,24),(7,19)],bronze)
        d.line([(3,12),(10,17),(13,15),(13,18),(18,19),(14,21),(19,27)],gold,2)
        d.line([(4,13),(10,18),(12,16)],sun)
        jewel(d,11,20,3)
        jewel(d,3,28,2)
    else:
        d.ellipse((3,11,28,24),VIOLET,bronze,2)
        for x,h in ((3,9),(9,6),(22,6),(28,9),(15,2)):
            base = 15+(x-15)*4//5
            d.polygon([(x,h),(base+4,21),(base,26),(base-4,21)],bronze)
            d.polygon([(x,h),(base,22),(base-3,20)],gold)
            d.line((x,h,base-3,19),sun)
            if x==15:
                jewel(d,x,13,3)
                d.point((15,14),GEM)
        d.polygon([(5,18),(15,22),(26,18),(25,24),(15,28),(6,24)],bronze)
        for y,c in ((18,sun),(19,gold),(22,gold),(23,sun)):
            d.line([(5,y),(15,y+4),(26,y)],c)
        for x in (8,15,23):
            jewel(d,x,23 if x==15 else 21,3 if x==15 else 2)
    mask = im.getchannel('A').filter(ImageFilter.MaxFilter(3))
    out = Image.new('RGBA',im.size,INK)
    out.putalpha(mask)
    out.alpha_composite(im)
    return out


def glyph(i):
    im = Image.new('RGBA',(16,16))
    d = ImageDraw.Draw(im)
    d.polygon([(1,4),(7,0),(14,3),(15,10),(8,15),(1,12)],INK,VIOLET)
    d.line([(1,7),(1,4),(7,0),(11,2)],steel)
    d.arc((3,3,12,12),10,160,VIOLET)
    strokes = [
        [(3,5,5,9,8,3,10,9,13,5,11,11,5,11,3,5)],
        [(3,12,12,3,10,7,6,11),(3,8,7,12)],
        [(4,4,2,8,5,12),(11,4,13,8,10,12),(8,3,8,10)],
        [(2,7,8,4,6,8,13,6,5,12,8,9,2,10)],
        [(3,4,8,6,12,4,11,9,8,12,4,9,3,4),(6,7,10,7)],
        [(4,4,2,7,4,11),(11,4,13,7,11,11),(6,5,9,8,6,11)],
        [(4,11,10,4),(3,5,6,8,10,8,12,5,6,3,3,5),(6,10,9,13)],
        [(4,5,11,5,8,12,4,5),(4,10,11,10,8,3,4,10)],
        [(2,8,6,5,10,5,13,8,10,11,6,11,2,8),(8,3,8,4)],
        [(3,5,5,7,8,3,11,7,13,5,11,10,8,13,4,10,3,5)],
        [(2,7,6,8,3,4,8,7,13,4,10,8,13,7,8,12,2,7)],
        [(3,7,5,8,5,4,8,2,11,4,11,8,13,7,12,12,4,12,3,7),(6,10,10,10)]
    ][i]
    for path in strokes:
        d.line(path,bronze,2)
        d.line(path,silver if i in (1,3,8,10) else sun)
    jewel(d,*[(8,10),(6,10),(8,6),(10,7),(8,9),(7,8),(8,5),(8,8),(8,8),(8,9),(8,9),(8,6)][i],2)
    return im


def build():
    preview = Image.new('RGBA',(182,104),'#252339')
    for i,name in enumerate(('broken_crown_blade','unclaimed_crown')):
        im = equipment(i==0)
        save_png(im,ASSETS/f'textures/item/{name}.png')
        preview.alpha_composite(im,(7,10+i*49))
    for i,node in enumerate(read_json(ROOT/'src/main/resources/data/sincrown/skill_trees/pride.json')['nodes']):
        im = glyph(i)
        save_png(im,ASSETS/f"textures/skill/{node['id']}.png")
        preview.alpha_composite(im,(54+21*(i%6),6+22*(i//6)))
    plate = Image.new('RGBA',(120,42))
    d = ImageDraw.Draw(plate)
    d.polygon([(0,8),(8,1),(111,1),(119,8),(119,33),(111,40),(8,40),(0,33)],INK,bronze)
    for y in range(3,39):
        d.line((8,y,111,y),(30-y//3,19,50-y//2,233))
    for x in (4,115):
        d.line((x,7,x,34),gold)
        jewel(d,x,21,4)
    d.line((10,1,109,1),sun)
    for x in (9,110):
        d.line((x,10,x,30),VIOLET)
    d.line((19,38,100,38),VIOLET)
    for x in (14,60,105):
        jewel(d,x,3,2)
    save_png(plate,ASSETS/'textures/gui/pride_plate.png')
    preview.alpha_composite(plate,(53,54))
    save_png(preview.resize((910,520),Image.Resampling.NEAREST),PREVIEWS/'pride.png')
