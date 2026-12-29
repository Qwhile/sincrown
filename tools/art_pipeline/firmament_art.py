"""Inverted Firmament: ivory, fracture gold and a polar crown."""
from pathlib import Path
from itertools import product
from math import cos, sin, tau
import random

import numpy as np
from PIL import Image, ImageColor, ImageDraw, ImageFilter, ImageFont

from .common import ASSETS, PREVIEWS, save_png, write_json
from .envy import paper, cut
INK, PLUM, ROSE, PINK = '#140C22','#381654','#A071E4','#F2D6FF'
MARBLE, VELVET, WINE, RUBY = '#F9FCFF','#211032','#55277D','#7741B0'
BLUSH, STEEL, PEWTER, PEARL = '#D4ACFF','#485866','#B7C6D2','#FFFFFF'
from .pixel_art import sprite_strip
from .preview_renderer import block_sheet, sheet

STONE, BRICKS, PILLAR, FRAME, CRYSTAL, ALTAR, PORTAL = (
    'firmament_marble', 'cracked_gilded_marble', 'firmament_pillar', 'firmament_portal_frame',
    'firmament_crystal', 'firmament_summon_altar', 'firmament_portal')
BLOCKS = (STONE,BRICKS,PILLAR,FRAME,ALTAR,PORTAL)
CAP = 'firmament_pillar_top'
BLOCK = ASSETS/'textures/block'
ITEM = ASSETS/'textures/item'
FOG = '#381654'
GILT, GOLD, BRONZE = '#FFE2AE', '#BC903F', '#725026'
AMETHYST, LILAC = '#8295AC', '#C1CED9'


def blend(c1, c2, t):
    a, b = map(ImageColor.getrgb, (c1, c2))
    return tuple(round(x+(y-x)*t) for x,y in zip(a,b))


def tile(name):
    im, d = paper(16)
    rng = random.Random(name)
    # Tileable mineral inclusions and fine violet capillaries run through the pale blocks.
    for x,y in product(range(16), repeat=2):
        a,b = x*tau/16, y*tau/16
        vein = abs(sin(a+b+.37*cos(a-2*b)+.13*cos(4*a+b)))
        shade = .095 + rng.random()*.12 + .045*cos(2*a-b) + .015*(x+y)/3
        d.point((x,y),blend(MARBLE, AMETHYST, shade + .21*max(0,1-3.4*vein)))
        if vein < .09: d.point((x,y),blend(MARBLE, PEWTER,.75))
    if name == STONE:
        return im
    if name == BRICKS:
        for path in ([(1,0),(5,5),(4,8),(10,10),(11,14),(15,15)],[(5,5),(9,4),(11,1)],[(6,9),(2,12),(0,12)]):
            d.line(path,BRONZE,2)
            d.line([(x-1,y) for x,y in path],GOLD)
            d.point(path[1],GILT)
    elif name == PILLAR:
        for x,c in enumerate((AMETHYST,MARBLE,PEARL,PEWTER,STEEL,LILAC,MARBLE,PEARL,
                              MARBLE,PEWTER,AMETHYST,STEEL,MARBLE,LILAC,PEWTER,AMETHYST)):
            d.line((x,0,x,15),c)
        for y in (0,):
            d.rectangle((0,y,15,y+2),PEWTER)
            d.line((0,y,14,y),MARBLE)
            d.line((1,y,5,y),PEARL)
            d.line((0,y+2,15,y+2),STEEL)
            for x in (2,7,8,13): d.point((x,y+1),GOLD)
        for x in (3,8,12):
            d.line((x,3,x,15),PEARL)
            d.line((x+1,3,x+1,15),PEWTER)
    elif name == CAP:
        for i,c in enumerate((AMETHYST,PEARL,PEWTER)):
            d.rectangle((i,i,15-i,15-i),outline=c)
        d.polygon([(7,2),(13,7),(8,13),(2,8)],LILAC,BRONZE)
        d.polygon([(7,4),(11,7),(8,11),(4,8)],PLUM,GILT)
        d.rectangle((7,7,8,8),ROSE)
        d.point((7,7),PINK)
    elif name == CRYSTAL:
        # Reflection planes: beveled pale lips, brilliant lilac veins, plum refraction.
        for x,y in product(range(16),repeat=2):
            u,v = x-7.5,y-7.5
            if abs(u)+abs(v)>10: color = WINE if u+v<0 else PLUM
            elif u<v*.55-2: color = ROSE if u<0 else BLUSH
            elif v<-.6*abs(u): color = BLUSH if u<0 else ROSE
            else: color = RUBY if u<4 else WINE
            if min(x,y)==0: color = PINK
            if max(x,y)==15: color = PLUM
            d.point((x,y),color)
        d.line([(1,6),(6,1),(11,1)],PEARL)
        d.line([(3,10),(6,5),(7,7),(7,11)],PINK)
        d.line([(8,13),(12,11),(13,6)],ROSE)
    else:
        d.rectangle((0,0,15,15),VELVET,INK)
        for x,y in product((1,14),repeat=2):
            d.point((x,y),GOLD)
            d.point((x+(1 if x==1 else -1),y),BRONZE)
        if name == FRAME:
            # Tangled, inward-facing thorn teeth continue across portal jambs.
            for flip in (False,True):
                for path,c in (([(0,7),(3,7),(6,2),(10,1),(13,4),(12,7),(15,8)],WINE),
                               ([(3,7),(2,3),(5,5)],ROSE), ([(8,0),(7,3),(10,5)],BRONZE),
                               ([(10,1),(13,4),(13,6)],BLUSH)):
                    d.line([(15-x,15-y) if flip else (x,y) for x,y in path],c)
            d.polygon([(7,2),(12,7),(8,13),(3,8)],INK,GOLD)
            d.polygon([(7,4),(10,7),(8,11),(5,8)],RUBY,WINE)
            d.line([(6,8),(7,5),(8,7),(8,10)],ROSE)
            d.line((7,6,7,8),PINK)
        else:
            d.ellipse((1,1,14,14),PLUM,GOLD)
            d.arc((1,1,14,14),155,267,GILT)
            d.ellipse((3,3,12,12),INK,ROSE)
            for x,y in product((3,12),repeat=2): d.point((x,y),PINK)
            d.line([(4,6),(6,5),(7,7),(9,5),(11,6),(8,10),(7,10),(4,6)],BLUSH)
            d.rectangle((7,7,8,8),ROSE)
            d.point((7,7),PEARL)
    return im


def portal(frame):
    im,d = paper(16)
    # The wave field and all petals wrap on both UV axes and over time.
    for x,y in product(range(16),repeat=2):
        a,b = x*tau/16, (y+frame)*tau/16
        drape = sin(a*2+.9*cos(b))+.46*sin(3*a+b)+.32*cos(5*a-b)
        edge = max(0,1-abs(drape-.53)*2.5)
        shade = .5+.25*drape
        c = blend(VELVET, RUBY, shade) if not edge else blend(WINE, BLUSH, edge)
        d.point((x,y),c+(int(86+76*shade+42*edge),))
    for i,(x,y) in enumerate(((2,3),(9,12),(12,5),(5,10))):
        x += round(1.7*sin(frame*tau/16+i))
        for u,v,col in ((0,0,PINK),(1,0,BLUSH),(0,1,ROSE),(-1,2,RUBY)):
            if i>1 and (u or v): continue
            d.point(((x+u)%16,(y+v-frame)%16),ImageColor.getrgb(col)+(230,))
    return im


def star(d,x,y,c):
    d.line((x-1,y,x+1,y),c)
    d.line((x,y-1,x,y+1),c)
    d.point((x,y),PEARL)


def key(frame):
    im,d = paper()
    # Forged wards, swept collar, a climbing stem and a inverted crown in an open bow.
    d.polygon([(1,26),(16,11),(20,15),(13,22),(16,25),(14,27),(11,24),
               (9,26),(11,28),(9,30),(5,26),(3,28)],BRONZE,GOLD)
    d.line((2,25,16,11),GILT)
    d.line((3,26,16,13),PEARL)
    d.line((5,25,9,29),GILT)
    d.line((11,21,15,25),GILT)
    d.line([(3,28),(3,23),(6,22),(9,23),(11,20),(10,16),(13,15)],WINE,2)
    d.line([(3,25),(6,22),(9,23),(11,20),(10,16)],ROSE)
    d.polygon([(6,22),(5,18),(8,21)],RUBY)
    d.line([(11,18),(15,18),(14,19)],BLUSH)
    for x in (11,14):
        d.line((x,25-x,x+6,31-x),GOLD,3)
        d.line((x,24-x,x+6,30-x),GILT)
        d.point((x+3,28-x),ROSE)
    d.ellipse((12,2,29,19),outline=BRONZE,width=2)
    d.arc((12,2,29,19),130,307,GILT)
    d.arc((12,2,29,19),10,118,GOLD)
    d.polygon([(13,13),(9,6),(16,9),(15,3),(20,7),(27,3),(25,10),(30,15),(23,14),(26,21),(18,15)],WINE,PLUM)
    crown(d,21,10)
    d.line((25,5,29,1),GOLD,2)
    d.point((29,1),PEARL)
    a = tau*frame/16
    star(d,round(21+8*cos(a)),round(10+8*sin(a)),BLUSH)
    return cut(im)


def seal(frame):
    im,d = paper()
    # Folded tails beneath a gold-edged wax impression.
    for side in (-1,1):
        def p(u,v): return (16+side*u,v)
        d.polygon([p(8,13),p(14,28),p(9,26),p(7,30),p(2,20)],PLUM,WINE)
        d.polygon([p(7,16),p(12,26),p(8,24),p(7,27),p(5,18)],RUBY)
        d.line((p(5,19),p(8,25)),ROSE)
        d.line((p(8,19),p(11,25)),GOLD)
    def polar(r,i):
        a = i*tau/16
        return round(15.5+r*cos(a)),round(13+r*sin(a))
    edge = [polar(r,i+j) for i in range(16) for j,r in ((0,11),(.37,12.5),(.68,12.5))]
    d.polygon(edge,WINE,PLUM)
    for a,b in zip(edge,edge[1:]+edge[:1]):
        if sum(a)<25: d.line((a,b),BLUSH)
    d.ellipse((5,3,26,23),RUBY,GOLD)
    d.ellipse((7,5,24,21),VELVET,PLUM)
    d.arc((5,3,26,23),155,284,GILT)
    crown(d,16,13)
    for x,y in ((7,13),(16,5),(24,13),(16,21)): d.point((x,y),GILT)
    star(d,*polar(10,frame),PINK)
    return cut(im)


def crown(d,x,y):
    d.polygon([(x+i,y+j) for i,j in [(-6,-4),(6,-4),(5,4),(3,1),(0,6),(-3,1),(-5,4)]],GOLD,BRONZE)
    d.line((x-5,y-3,x+5,y-3),GILT)
    d.polygon([(x,y-3),(x+2,y),(x,y+3),(x-2,y)],PLUM)
    star(d,x,y,ROSE)


def fragment(dust):
    im,d=paper(16)
    if dust:
        for x,y,r in [(5,9,4),(10,10,4),(9,6,3),(4,5,1),(12,2,1),(2,12,1)]:
            d.polygon([(x-r,y+2),(x,y-r),(x+r,y+1),(x,y+3)],GOLD,BRONZE)
            d.line((x-r,y+1,x,y-r),GILT)
            d.point((x,y),PEARL)
    else:
        d.polygon([(2,12),(5,4),(12,1),(10,6),(14,5),(9,13),(4,14)],PEWTER,STEEL)
        d.polygon([(3,12),(6,5),(11,2),(8,9)],MARBLE)
        d.line([(5,12),(7,7),(10,8),(12,6)],GOLD)
    return cut(im)


def egg(dancer):
    im,d = paper(16)
    shell = [(6,1),(9,1),(12,4),(14,9),(13,12),(10,14),(5,14),(2,12),(1,9),(3,4)]
    d.polygon(shell,PEWTER if dancer else PLUM,VELVET)
    d.polygon([(6,2),(9,2),(12,6),(10,11),(6,12),(2,9),(4,5)], MARBLE if dancer else WINE)
    if dancer:
        d.polygon([(4,5),(7,6),(10,4),(11,8),(7,12),(4,9)],PEARL)
        for x in (4,8): d.line((x,7,x+2,8 if x==4 else 6),INK)
        d.line((6,10,7,10),ROSE)
        d.line([(2,8),(5,12),(10,13),(13,9)],BRONZE)
        d.polygon([(5,3),(8,2),(11,4),(8,5)],RUBY)
    else:
        d.line([(2,7),(5,9),(7,6),(10,8),(12,5)],GOLD)
        d.polygon([(3,8),(3,3),(5,9),(6,6),(8,10),(12,7),(9,12),(6,12)],RUBY)
        d.line([(3,4),(5,9),(6,6),(8,10),(12,7)],BLUSH)
        d.line([(6,12),(9,12),(12,10)],ROSE)
        d.line((7,2,9,4),ROSE)
    d.point((7,3),PINK)
    d.point((4,5),PEARL)
    return cut(im)


def model(name):
    parts = []
    def box(x,y,z,w,h,depth,side,cap=None,uv=None):
        faces = {}
        for f in ('up','down','north','south','east','west'):
            horizontal = cap and f in ('up','down')
            tex = cap if horizontal else side
            faces[f] = {'texture':'#'+tex, 'uv':[0,0,16,16] if horizontal or not uv else uv}
        parts.append({'from':[x-w/2,y,z-depth/2], 'to':[x+w/2,y+h,z+depth/2], 'faces':faces})
        if side in (CRYSTAL, PORTAL):
            parts[-1]['shade'] = False
    if name == ALTAR:
        # Open marble tabernacle with an inverted garnet heart in the center.
        box(8,0,8,16,2,16,PILLAR,CAP,[0,0,16,2])
        box(8,2,8,14,1,14,FRAME,CAP,[1,5,15,6])
        for x,z in product((2.5,13.5),repeat=2):
            box(x,3,z,3,8,3,PILLAR,CAP,[5,2,11,14])
        for y,w,h in ((4,2,1),(5,4,2),(7,6,2),(9,4,1)):
            box(8,y,8,w,h,w,CRYSTAL,CRYSTAL,[8-w,20-2*(y+h),8+w,20-2*y])
        box(8,11,8,14,1,14,FRAME,CAP,[1,5,15,6])
        box(8,12,8,16,2,16,PILLAR,ALTAR,[0,13,16,15])
        for x,z in product((1,15),repeat=2):
            box(x,14,z,2,2,2,CRYSTAL)
    elif name == PORTAL:
        box(8,0,8,16,16,2,name)
        parts[0]['faces'] = {f:parts[0]['faces'][f] for f in ('north','south')}
    else:
        box(8,0,8,16,16,16,name,CAP if name==PILLAR else None)
        for f,face in parts[0]['faces'].items(): face['cullface'] = f
    materials = {f['texture'][1:] for part in parts for f in part['faces'].values()}
    textures = {key:'sincrown:block/'+key for key in sorted(materials)}
    textures['particle'] = 'sincrown:block/'+name
    result = {'parent':'minecraft:block/block','textures':textures,'elements':parts}
    if name == PORTAL: result['render_type'] = 'minecraft:translucent'
    if name in (CRYSTAL,PORTAL): result['ambientocclusion'] = False
    return result


def sky():
    # Sample periodic longitude; fade both poles and match the biome at the horizon.
    y,x=np.mgrid[0:512,0:1024]
    a=x*tau/1023
    v=y/511
    rng=np.random.default_rng(431)
    clouds=np.zeros_like(a)
    for k in (8,16,32,64,128,256):
        grid=rng.random((k//2,k))
        grid=np.tile(grid,(1,3))
        noise=Image.fromarray(grid.astype('float32')).resize((3072,512),Image.Resampling.BICUBIC)
        clouds+=(np.asarray(noise)[:,1024:2048]-.5)*(8/k)**.55
    mist=np.clip(.63+clouds,0,1)*np.exp(-((v-.69+.045*clouds)/.10)**2)
    light=np.maximum(0,np.cos(12*a+.7*np.sin(6*a)))**68*np.exp(-((v-.21)/.17)**2)
    brightness=(mist*1.3+.54*light)*np.sin(np.pi*v)**.55
    dark=np.array([12,11,28]) + np.exp(-((v-.50)/.17)**2)[:,:,None]*[44,11,56]
    rgb=dark+(np.array([248,253,255])-dark)*brightness[:,:,None]
    im=Image.fromarray(np.uint8(np.clip(rgb,0,255)))
    d=ImageDraw.Draw(im)
    for i in range(1250):
        u,w=map(int,(rng.integers(3,1021),rng.integers(9,244)))
        for h in (w,511-w):
            if i%31==0: star(d,u,h,PINK)
            else: d.point((u,h),PEWTER if i%4 else PEARL)
    for col in range(1024):
        for row in (255,256): im.putpixel((col,row),ImageColor.getrgb(PLUM))
    im.paste(im.crop((0,0,1,512)),(1023,0))
    env=ASSETS/'textures/environment'
    save_png(im,env/'firmament_sky.png')
    raw=Image.open(Path(__file__).with_name('firmament_ivory.png')).convert('RGBA')
    raw.putalpha(Image.fromarray(np.uint8(np.clip((np.asarray(raw)[:,:,:3].max(axis=2).astype(float)-5)*9,0,255))))
    raw=raw.resize((512,512),Image.Resampling.LANCZOS)
    save_png(raw,env/'firmament_crown.png')
    board=Image.new('RGB',(1024,1024),PLUM)
    board.paste(im,(0,512))
    board.paste(raw,(256,0),raw)
    save_png(board,PREVIEWS/'firmament_sky.png')


def build():
    materials = []
    for name in (STONE,BRICKS,PILLAR,CAP,FRAME,CRYSTAL,ALTAR):
        path = BLOCK/f'{name}.png'
        save_png(tile(name),path)
        materials.append(path)
    for name in BLOCKS:
        ref = 'sincrown:block/'+name
        states = {'':{'model':ref}}
        if name == PILLAR:
            states = {'axis=y':{'model':ref},'axis=x':{'model':ref,'x':90,'y':90},'axis=z':{'model':ref,'x':90}}
        if name == PORTAL:
            states = {'axis=x':{'model':ref},'axis=z':{'model':ref,'y':90}}
        else:
            write_json(ASSETS/'models/item'/f'{name}.json',{'parent':ref})
        write_json(ASSETS/'blockstates'/f'{name}.json',{'variants':states})
        write_json(ASSETS/'models/block'/f'{name}.json',model(name))
    icons = {'marble_shard':fragment(False), 'crown_dust':fragment(True), 'faceless_praetorian_spawn_egg':egg(True), 'crown_cantor_spawn_egg':egg(False)}
    for name,icon in icons.items():
        path = ITEM/f'{name}.png'
        save_png(icon,path)
    for name in ('firmament_key','sovereign_seal',*icons):
        write_json(ASSETS/'models/item'/f'{name}.json',{'parent':'minecraft:item/generated',
                   'textures':{'layer0':'sincrown:item/'+name}})
    board = Image.new('RGB',(672,646),VELVET)
    for row,(path,fn) in enumerate(((ITEM/'firmament_key.png',key),(ITEM/'sovereign_seal.png',seal),
                                    (BLOCK/'firmament_portal.png',portal))):
        frames = [fn(i) for i in range(16)]
        sprite_strip(path,frames,2)
        for col,k in enumerate((0,4,8,12)):
            im = frames[k]
            if fn == portal: im = Image.fromarray(np.tile(np.asarray(im),(2,2,1)))
            im = im.resize((128,128),Image.Resampling.NEAREST)
            board.paste(im,(18+168*col,14+156*row),im)
    for i,(name,icon) in enumerate(icons.items()):
        x = i*168+84
        scaled = icon.resize((128,128),Image.Resampling.NEAREST)
        board.paste(scaled,(x-64,480),scaled)
        ImageDraw.Draw(board).text((x,614),name,PINK,ImageFont.load_default(13),anchor='ma')
    save_png(board,PREVIEWS/'firmament_pulses.png')
    block_sheet(ASSETS,BLOCKS,PREVIEWS/'firmament_blocks.png')
    sheet(materials,PREVIEWS/'firmament_materials.png',3)
    sky()


if __name__ == '__main__':
    build()
