"""Blackstone cloisonné, animated key and seal, and the hanging scales over the Treasury."""
from itertools import product
from math import cos, sin, tau
import random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageColor
from .common import ASSETS, PREVIEWS, save_png, write_json
from .greed import INK, SHADE, LO, BRASS, GOLD, HI, WAX, RUBY, GILT, RED
from .pixel_art import gem, outline, sprite_strip
from .preview_renderer import block_sheet, sheet
from .structure_builder import DATA

BLOCK, ITEM = ASSETS/'textures/block', ASSETS/'textures/item'
FRAME, BRICK, PILLAR, GEM, ALTAR, PORTAL = NAMES = ('gilded_blackstone_frame','treasury_bricks',
    'treasury_pillar','gilded_crystal_cluster','treasury_summon_altar','treasury_portal')
CAP, WAX_TILE = 'treasury_cap', 'treasury_wax'


def tile(name):
    rng = random.Random(name)
    im = Image.new('RGBA',(16,16), INK)
    d = ImageDraw.Draw(im)
    def bevel(x,y,w,h,bright=False):
        for a,b in product(range(w-1),range(h-1)):
            c = rng.choice((SHADE,SHADE,SHADE,'#221822'))
            if a*b==0: c = rng.choice((LO,BRASS,LO)) if bright else '#49303A'
            if a==w-2 or b==h-2: c = '#1A1119'
            d.point(((x+a)%16,y+b), c)
    if name==BRICK:
        for y in (0,4,8,12):
            for x in (0,8):
                offset = x+y%8
                bevel(offset,y,8,4,True)
                d.point(((offset+1)%16,y+1), BRASS)
                if rng.random()<.4: d.point(((offset+2)%16,y), GOLD)
        return im
    if name==GEM:
        for x,y in product(range(16),repeat=2):
            shade = (BRASS,GOLD,HI,GOLD,BRASS,LO,BRASS,GOLD,GOLD,BRASS,LO,LO,BRASS,GOLD,BRASS,LO)[x]
            if y<3-x%3 or x+y in (9,10,17): shade=HI
            if y>11+(x//3)%3: shade=LO if x%3 else SHADE
            d.point((x,y),shade)
        return im
    bevel(0,0,16,16,True)
    if name==PILLAR:
        for x in (1,5,9,13):
            d.rectangle((x,1,x+1,14), INK)
            d.line((x-1,1,x-1,13), LO)
        for y in (1,13):
            d.rectangle((0,y,15,y+1),BRASS)
            d.line((0,y,15,y),GOLD)
            for x in (2,12): d.point((x,y),HI)
        gem(d,7,7,3,GILT)
    elif name==WAX_TILE:
        d.ellipse((1,1,14,14), LO, GOLD)
        d.ellipse((2,2,13,13), WAX, RUBY)
        d.line((4,5,11,5),GOLD)
        d.line((7,4,7,11),HI)
        for x in (4,10): d.line([(x,6),(x-1,9),(x+2,9),(x+1,6)],GOLD)
    else:
        d.rectangle((1,1,14,14),outline=LO)
        for x,y in product((2,13),repeat=2):
            sx,sy = (1 if x==2 else -1),(1 if y==2 else -1)
            d.line([(x,y+sy*3),(x,y),(x+sx*3,y)],BRASS)
            d.point((x,y),GOLD)
        d.polygon([(7,2),(13,7),(8,13),(2,8)],INK,BRASS if name==FRAME else GOLD)
        if name==FRAME:
            gem(d,7,7,3,GILT)
            d.ellipse((6,6,9,9),INK)
            d.rectangle((7,8,8,11),INK)
            d.line((6,9,5,11),BRASS)
            d.line((9,9,10,11),LO)
        else: gem(d,7,7,4,RED)
    return im


def icon(key, phase):
    im = Image.new('RGBA',(32,32))
    d = ImageDraw.Draw(im)
    if key:
        # Filigreed bow, notched diagonal bit, garnet pin.
        d.polygon([(3,25),(20,8),(24,12),(13,23),(15,25),(12,28),(10,26),(7,29)],LO,BRASS)
        d.line((4,25,20,9),HI,2)
        d.line((6,26,20,12),GOLD,2)
        d.line([(8,23),(11,26),(13,24),(11,22)],GOLD)
        d.line([(4,26),(7,29),(9,27),(7,25)],GOLD,2)
        d.point((7,28),HI)
        d.polygon([(12,12),(19,4),(25,3),(29,7),(28,14),(20,21)],INK,GOLD,2)
        d.line([(13,12),(20,5),(25,4)],HI)
        d.line([(12,10),(21,19)],LO,4)
        d.line([(12,9),(22,19)],GOLD,2)
        for x,y in ((12,10),(21,19),(21,3),(28,10)): gem(d,x,y,2,GILT)
        gem(d,22,10,5,RED)
        gem(d,16,15,3,GILT)
    else:
        for sign in (-1,1):
            d.polygon([(16+sign*x,y) for x,y in [(1,17),(8,16),(12,29),(6,26),(4,30)]],WAX,INK)
            d.line((16+sign*6,20,16+sign*9,26),RUBY)
        d.ellipse((4,4,27,26),LO,BRASS,2)
        d.ellipse((4,2,27,24),SHADE,GOLD,2)
        d.arc((5,2,26,23),175,293,HI)
        d.ellipse((7,5,24,22),WAX,BRASS)
        d.arc((8,6,23,21),175,288,RUBY)
        d.line((10,10,21,10),GOLD)
        d.line((15,9,15,18),HI,2)
        d.line((12,18,19,18),GOLD,2)
        for x in (11,20):
            d.line([(x-2,15),(x,10),(x+2,15)],GOLD)
            d.pieslice((x-2,13,x+2,16),0,180,HI)
        gem(d,15,9,2,GILT)
        for i in range(8):
            a=tau*i/8
            d.point((round(15.5+9*cos(a)),round(13+9*sin(a))),HI)
    for x,y in product(range(32),repeat=2):
        c=im.getpixel((x,y))
        if c[3] and (x+2*y-round(phase*64))%64<5 and c[0]>90:
            d.point((x,y),HI if c[1]>100 else RUBY)
    if key:
        x,y=round(22+6*cos(phase*tau)),round(10+6*sin(phase*tau))
        d.line((x-1,y,x+1,y),HI)
        d.line((x,y-2,x,y+2),HI)
    return outline(im, INK)


def small(ingot):
    im=Image.new('RGBA',(16,16))
    d=ImageDraw.Draw(im)
    if ingot:
        d.polygon([(1,9),(4,5),(11,3),(14,5),(14,9),(6,13),(1,11)],SHADE,LO)
        d.polygon([(2,8),(4,5),(10,3),(13,5),(6,9)],BRASS,GOLD)
        d.line([(2,8),(6,10),(13,6)],HI)
        d.line((7,5,10,7),INK,2)
        d.line((10,8,10,10),GOLD)
        d.line((3,10,4,10),WAX)
    else:
        d.polygon([(2,2),(12,1),(14,3),(12,12),(9,11),(7,14),(2,12)],BRASS,LO)
        d.polygon([(2,2),(11,2),(10,10),(8,9),(6,12),(3,11)],HI,GOLD)
        for y in (4,6,8): d.line((4,y,9,y-1), LO)
        gem(d,11,10,3,RED)
    return outline(im,INK)


def gate(t):
    im=Image.new('RGBA',(16,16))
    colors=[ImageColor.getrgb(c) for c in (INK,SHADE,LO,BRASS,GOLD,HI)]
    for x,y in product(range(16),repeat=2):
        a,b=tau*x/16,tau*(y/16-t)
        f=.54+.25*sin(2*a+.72*sin(b))+.14*cos(b+a)+.12*cos(5*a-b)+.06*sin(b*3+a*2)
        i=max(0,min(5,int(f*6)))
        im.putpixel((x,y),colors[i]+(92+i*22,))
    return im


def model(name):
    parts=[]
    def box(x,y,z,w,h,d,mat,top=None):
        faces={}
        for f in ("north","south","east","west","up","down"):
            tex=top if top and f in ("up","down") else mat
            # Narrow trims must not squeeze a complete 16px tile into a single texel.
            span = w if f not in ("east","west") else d
            height = d if f in ("up","down") else h
            uv = [0,0,16,16]
            if min(span,height) <= 5 and tex != WAX_TILE:
                uv = [1,1,1+min(15,span),1+min(15,height)]
            faces[f]={"texture":"#"+tex,"uv":uv}
        parts.append({"from":[x-w/2,y,z-d/2],"to":[x+w/2,y+h,z+d/2],"faces":faces})
    if name==GEM:
        box(8,0,8,12,2,11,FRAME)
        for x,z,r,h in ((8,8,5,14),(4,6,3,8),(12,10,3,9),(7,12,3,6),(10,4,3,5),(4,10,2,4)):
            box(x,1,z,r,h-2,r,GEM)
            box(x,h-1,z,r-1,1,r-1,GEM)
            box(x,h,z,1,2,1,GEM)
    elif name==ALTAR:
        for w,y,h,mat,top in ((16,0,2,BRICK,CAP),(14,2,1,GEM,None),(12,3,2,FRAME,CAP),
                            (9,5,4,PILLAR,None),(13,9,2,BRICK,CAP),(15,11,1,GEM,WAX_TILE)):
            box(8,y,8,w,h,w,mat,top)
        for x,z in product((2,14),repeat=2):
            box(x,3,z,2,6,2,PILLAR)
            box(x,9,z,2,1,2,GEM)
        box(8,12,8,7,1,7,WAX_TILE)
        box(8,12,13,1,4,1,GEM)
        box(8,15,13,13,1,1,GEM)
        for x in (3,13):
            box(x,13,13,1,2,1,PILLAR)
            box(x,12,13,4,1,4,GEM)
    elif name==PORTAL:
        box(8,0,8,16,16,2,PORTAL)
        faces=parts[0]["faces"]
        parts[0].update(shade=False,faces={f:faces[f] for f in ("north","south")})
    else:
        box(8,0,8,16,16,16,name,CAP if name==PILLAR else None)
        for key,face in parts[0]["faces"].items(): face["cullface"]=key
    mats={f["texture"][1:] for part in parts for f in part["faces"].values()}
    result={"parent":"minecraft:block/block",
            "textures":{k:"sincrown:block/"+k for k in sorted(mats)},"elements":parts}
    result["textures"]["particle"]="sincrown:block/"+(FRAME if name==ALTAR else name)
    if name==PORTAL: result.update(render_type="minecraft:translucent",ambientocclusion=False)
    return result


def sky():
    w,h=1024,512
    y,x=np.mgrid[:h,:w]
    angle=tau*x/(w-1)
    t=y/h
    rng=random.Random(310)
    strands=sum(np.cos(angle*i+1.6*np.cos(8*t+i)+rng.random()*tau)/i**.27 for i in (3,7,9,16,24,43,73,125))
    cloud=np.exp(-((t-.30+.032*strands)/.14)**2)
    bands=cloud*(.13+np.maximum(0,strands)**2*.14)
    field=np.array([14,11,10])+bands[...,None]*[130,78,15]+cloud[...,None]*[20,8,16]
    stars=Image.new('RGB',(w,h))
    d=ImageDraw.Draw(stars)
    for _ in range(830):
        u,v=rng.randrange(24,1000),rng.randrange(27,235)
        tone=rng.choice((LO,LO,BRASS,GOLD))
        if rng.random()<.14:
            d.line((u,v,u,v+rng.randrange(3,40)),LO)
            d.line((u,v,u,v+3),tone)
        d.point((u,v),tone)
    cx,cy=512,147
    for r in (76,80,97):
        d.ellipse((cx-r,cy-r,cx+r,cy+r),outline=BRASS if r==80 else LO)
    for i in range(60):
        a=i*tau/60
        d.line([(cx+r*cos(a),cy+r*sin(a)) for r in (82,94 if i%5==0 else 86)],GOLD if i%15==0 else BRASS)
    d.polygon([(cx,64),(cx+6,108),(cx+3,172),(cx+17,191),(cx-17,191),(cx-3,172),(cx-6,108)],LO,BRASS)
    d.polygon([(cx-63,125),(cx,104),(cx+63,125),(cx,113)],LO,GOLD)
    for u in (cx-58,cx+58):
        for side in (-1,1): d.line((u,124,u+side*23,168),BRASS,2)
        d.pieslice((u-24,149,u+24,187),0,180,LO,BRASS,2)
        d.line((u-24,168,u+24,168), GOLD,2)
        gem(d,u,124,4,GILT)
        gem(d,u,181,4,RED)
    gem(d,cx,109,12,GILT)
    gem(d,cx,109,8,RED)
    d.line((cx,192,cx,225),BRASS,2)
    gem(d,cx,210,6,GILT)
    for blur,gain in ((3,.64),(13,.55)):
        field+=np.asarray(stars.filter(ImageFilter.GaussianBlur(blur)))*gain
    field+=np.asarray(stars)
    fog=np.exp(-((y-256)/32)**2)[...,None]
    field=field*(1-fog)+fog*[48,32,42]
    field[:26]=[14,11,10]+(field[:26]-[14,11,10])*(y[:26]/26)[...,None]
    field[:, -1]=field[:, 0]
    out=Image.fromarray(np.clip(field,0,255).astype('uint8'))
    save_png(out,ASSETS/'textures/environment/treasury_sky.png')
    save_png(out.crop((0,0,w,288)),PREVIEWS/'treasury_sky.png')


def build():
    files=[]
    for name in (FRAME,BRICK,PILLAR,GEM,CAP,WAX_TILE):
        path=BLOCK/(name+'.png')
        save_png(tile(name),path)
        files.append(path)
    for name in NAMES:
        ref='sincrown:block/'+name
        states={'':{'model':ref}}
        if name==PILLAR:
            states={'axis=y':{'model':ref},'axis=x':{'model':ref,'x':90,'y':90},'axis=z':{'model':ref,'x':90}}
        if name==PORTAL: states={'axis=x':{'model':ref},'axis=z':{'model':ref,'y':90}}
        write_json(ASSETS/'blockstates'/(name+'.json'),{'variants':states})
        write_json(ASSETS/'models/block'/(name+'.json'),model(name))
        if name!=PORTAL: write_json(ASSETS/'models/item'/(name+'.json'),{'parent':ref})
        if name not in (PORTAL,ALTAR):
            write_json(DATA/'loot_table/blocks'/(name+'.json'),{'type':'minecraft:block','pools':[{
                'rolls':1,'entries':[{'type':'minecraft:item','name':'sincrown:'+name}],
                'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    strips=[]
    for name in ('treasury_key','vault_seal','taxman_ledger','warden_ingot'):
        path=ITEM/(name+'.png')
        write_json(ASSETS/'models/item'/(name+'.json'),{'parent':'minecraft:item/generated','textures':{'layer0':'sincrown:item/'+name}})
        if name in ('treasury_key','vault_seal'):
            frames=[icon(name=='treasury_key',i/16) for i in range(16)]
            sprite_strip(path,frames,2)
            strips.append(frames)
        else:
            save_png(small(name=='warden_ingot'),path)
            files.append(path)
    for mob in ('gilded_taxman','vault_warden'):
        write_json(ASSETS/'models/item'/(mob+'_spawn_egg.json'),{'parent':'minecraft:item/template_spawn_egg'})
    strips.append([gate(i/16) for i in range(16)])
    sprite_strip(BLOCK/(PORTAL+'.png'),strips[-1],2)
    board=Image.new('RGB',(672,468),INK)
    for j,frames in enumerate(strips):
        for i,k in enumerate((0,4,8,12)):
            im=frames[k] if j!=2 else Image.fromarray(np.tile(np.asarray(frames[k]),(2,2,1)))
            im=im.resize((128,128),Image.Resampling.NEAREST)
            board.paste(im,(18+i*168,14+156*j),im)
    save_png(board,PREVIEWS/'treasury_pulses.png')
    block_sheet(ASSETS,NAMES,PREVIEWS/'treasury_blocks.png')
    sheet(files,PREVIEWS/'treasury_materials.png')
    sky()
