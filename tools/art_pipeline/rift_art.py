"""Mirror Rift materials, architectural models, pulse strips and the celestial fault."""
from itertools import product
from math import cos, sin, tau
import random

import numpy as np
from PIL import Image, ImageColor, ImageDraw, ImageFilter

from .common import ASSETS, PREVIEWS, save_png, write_json
from .pixel_art import DEEP, JADE, MINT, SILVER, STEEL, VOID, VIOLET, gem, outline, sprite_strip
from .preview_renderer import block_sheet, sheet
from .structure_builder import DATA

BLOCK = ASSETS/"textures/block"
ITEM = ASSETS/"textures/item"
STONE, BRICK, PILLAR, CAP, GEM, ALTAR, PORTAL = (
    "mirror_stone","mirror_stone_bricks","mirror_pillar","mirror_pillar_end",
    "fractured_emerald_crystal","mirror_summon_altar","mirror_portal")
PALETTE = [VOID,"#101922","#16232C","#1D3039","#2c4248","#405962","#779698"]


def material(name):
    im=Image.new("RGBA",(16,16))
    d=ImageDraw.Draw(im)
    rng=random.Random(454)
    for y,x in product(range(16),repeat=2):
        v=(x+2*y)%16
        k=2+(v<6)+(v==2)+rng.choice((0,0,0,-1,1))
        if name==BRICK:
            u=(x+8*(y//8))%16
            if y%8==7 or u==15: k=0
            elif y%8==0 or u==0: k+=1
            elif y%8==6 or u==14: k-=1
        if name==PILLAR:
            k=[0,5,4,1,3,1,2,4,3,2,1,2,0,5,3,0][x]+int(rng.random()<.13)
        d.point((x,y), PALETTE[k])
    if name==STONE:
        crack=[(-1,10),(3,8),(5,8),(9,3),(11,3),(15,10)]
        d.line(crack,VOID)
        d.line([(2,9),(5,9),(7,6)],"#476469")
        d.line([(9,4),(12,5),(13,8)],SILVER)
        d.line([(5,9),(6,11),(5,13)],VOID)
        d.point((6,8),"#79ACA6")
    if name==BRICK:
        for x,y in ((1,1),(9,9)):
            d.line((x,y,x+2,y),"#556c77")
            d.line((x+3,y+1,x+4,y+1),"#314d51")
    if name==PILLAR:
        for x in (4,11):
            d.line((x,1,x,14),DEEP)
            d.line((x,5,x,10),"#2e896e")
        d.polygon([(7,0),(11,7),(8,15),(4,8)],VOID)
        gem(d,7,7,4,(SILVER,STEEL,"#83abb0"))
        gem(d,7,7,2)
    if name==CAP:
        for i,c in enumerate((VOID,SILVER,"#283943",VOID,DEEP,"#11262c")):
            d.rectangle((i,i,15-i,15-i),outline=c)
        gem(d,7,7,3)
    if name==GEM:
        for y,x in product(range(16),repeat=2):
            col=["#05242b","#0a453b",DEEP,"#159975",JADE,"#65e5bf",MINT]
            i=3-(y//6)+(x<6)+(x==1 or x==9)-(x>9)+(x+y<9)+(x+y in (10,11))
            d.point((x,y),col[max(0,min(6,i))])
        d.line([(3,1),(6,8),(2,13)],DEEP)
        d.line([(6,9),(4,11)],JADE)
    return im


def gate(t):
    im=Image.new("RGBA",(16,16))
    for x,y in product(range(16),repeat=2):
        a,b = tau*x/16,tau*(y/16+t)
        v=sin(a*2+sin(b)+.72*sin(a+b))+cos(b-a)*.37
        color=("#271d48",VIOLET,"#133441",DEEP,"#188569",JADE,MINT)[
            sum(v>k for k in (-1.08,-.7,-.4,.45,.85,1.27))]
        im.putpixel((x,y),(*ImageColor.getrgb(color),round(145+55*abs(v))))
    return im


def icon(key,phase):
    im=Image.new("RGBA",(32,32))
    d=ImageDraw.Draw(im)
    pulse=(cos(tau*phase)+1)/2
    glow=tuple(round(a+(b-a)*pulse) for a,b in zip((22,129,97),(170,255,233)))
    if key:
        for off,col,w in ((0,VOID,6),(-1,STEEL,4),(0,SILVER,2),(1,"#ac8349",1)):
            d.line((4+off,27,20+off,11),col,w)
        for x,y in ((4,26),(8,22)):
            d.line((x,y,x+4,y+4),"#825536",3)
            d.line((x,y-1,x+4,y+3),"#ffde93")
        d.line((11,15,17,21),VOID,5)
        d.line((11,15,17,21),"#d7aa5b",3)
        d.line((10,14,16,20),"#ffe2a1")
        for r,col in ((9,"#815231"),(8,"#e0bc7c"),(7,VOID),(5,STEEL),(4,DEEP)):
            d.regular_polygon((21,10,r),8,fill=col)
        for x,y in ((13,10),(21,2),(29,10),(21,18)):
            gem(d,x,y,2,("#98704a","#cfa55c","#ffefb3"))
        gem(d,21,10,4,(DEEP,JADE,glow))
        d.line((21,8,21,12),VOID)
        d.line((4,26,10,20),glow)
    else:
        for s in (-1,1):
            x=lambda a:15+s*a
            d.polygon([(x(2),4),(x(11),8),(x(14),14),(x(12),22),(x(5),28),(x(3),24),
                       (x(10),18),(x(8),10)],SILVER)
            d.line([(x(2),4),(x(11),8),(x(14),14)],MINT if s<0 else STEEL,2)
            d.line([(x(11),12),(x(12),18),(x(6),25)],VIOLET,2)
            gem(d,x(12),17,2,(DEEP,glow,MINT))
        for r,col in ((13,VIOLET),(11,"#8453ae"),(10,VOID),(9,DEEP),(7,JADE)):
            d.polygon([(15,16-r),(15+int(.72*r),16),(15,16+r),(15-int(.72*r),16)],col)
        d.polygon([(15,7),(16,15),(10,18)],glow)
        d.polygon([(15,24),(15,16),(21,14)],"#137d61")
        d.line([(16,4),(14,13),(18,16),(13,19),(16,28)],VOID,2)
        d.line([(16,6),(15,13),(19,16),(14,19)],glow)
        gem(d,15,16,3,(VIOLET,"#b58ce6",MINT))
        for i in range(4):
            a=phase*tau+i*tau/4
            d.point((15+round(12*cos(a)),16+round(12*sin(a))),MINT)
    return outline(im)


def small(plate):
    im=Image.new("RGBA",(16,16))
    d=ImageDraw.Draw(im)
    if plate:
        d.polygon([(1,6),(8,2),(14,5),(13,11),(7,14),(2,11)],SILVER,STEEL)
        d.polygon([(2,6),(8,3),(13,5),(7,10)],"#28404b")
        d.line([(1,6),(7,10),(14,5)],MINT)
        d.line([(3,10),(7,12),(12,9)],DEEP)
        gem(d,7,6,2)
    else:
        d.polygon([(2,14),(5,6),(13,1),(10,11)],DEEP)
        d.polygon([(2,14),(5,6),(13,1),(7,9)],JADE)
        d.line([(3,12),(5,6),(12,2)],MINT)
        d.line([(13,2),(8,9),(9,10)],STEEL)
        d.polygon([(11,13),(14,9),(14,12)],JADE)
    return outline(im)


def model(name):
    parts=[]
    def box(x,y,z,w,h,d,mat,top=None):
        faces={}
        for f in ("north","south","east","west","up","down"):
            tex=top if top and f in ("up","down") else mat
            faces[f]={"texture":"#"+tex,"uv":[0,0,16,16]}
        parts.append({"from":[x-w/2,y,z-d/2],"to":[x+w/2,y+h,z+d/2],"faces":faces})
    if name==GEM:
        box(8,0,8,12,2,11,STONE)
        for x,z,r,h in ((8,8,5,14),(4,6,3,8),(12,10,3,9),(7,12,3,6),(10,4,3,5),(4,10,2,4)):
            box(x,1,z,r,h-2,r,GEM)
            box(x,h-1,z,r-1,1,r-1,GEM)
            box(x,h,z,1,2,1,GEM)
    elif name==ALTAR:
        for width,y,h,mat,top in ((16,0,2,BRICK,CAP),(14,2,1,"gilt",None),(12,3,2,STONE,CAP),
                                  (9,5,5,PILLAR,None),(13,10,2,"frieze",CAP),(15,12,1,BRICK,"basin")):
            box(8,y,8,width,h,width,mat,top)
        for x,z in product((2,14),repeat=2):
            box(x,3,z,2,7,2,"obsidian")
            box(x,9,z,2.3,1,2.3,"gilt")
            box(x,13,z,2,2,2,GEM)
            box(x,15,z,1,1,1,GEM)
        box(8,13.8,8,4,2,4,GEM)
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
    result["textures"]["particle"]="sincrown:block/"+(STONE if name==ALTAR else name)
    if name==PORTAL: result.update(render_type="minecraft:translucent",ambientocclusion=False)
    return result


def sky():
    """Periodic cloud bands and bifurcating, luminous faults on a 2:1 sphere."""
    w,h=1024,512
    y,x=np.mgrid[:h,:w]
    a=tau*x/w
    v=y/h
    cloud=0
    rng=random.Random(82)
    for i in (1,2,4,8,16,32):
        sin_field=np.sin(a*i+np.sin(y*i/40)+rng.random()*tau)
        cloud+=sin_field*np.cos(y*i/32+sin_field)/i**.65
    band=np.exp(-((v-.31-.06*np.cos(3*a)-.04*cloud)/.1)**2)
    fog=np.exp(-((v-.50)/.09)**2)
    field=np.array([7,11,21])+band[...,None]*[6,56,45]+fog[...,None]*[8,47,35]
    lights=Image.new("RGB",(w,h))
    d=ImageDraw.Draw(lights)
    for _ in range(680):
        px,py=rng.randrange(w),rng.randrange(25,226)
        c=rng.choice((SILVER,STEEL,DEEP,"#37555B"))
        d.point((px,py),c)
        if rng.random()<.06:
            d.line((px-1,py,px+1,py),c)
            d.line((px,py-2,px,py+2),c)
            d.point((px,py),MINT)
    for cx,cy in ((170,145),(510,115),(835,173)):
        for i in range(5):
            u,b=cx+rng.randrange(-64,64),cy+rng.randrange(-30,10)
            for k in range(7):
                nx,ny=u+rng.randrange(-12,19),b-rng.randrange(3,13)
                d.polygon([(u,b),(nx,ny),(u+2,b-4)],DEEP if k>2 else VIOLET)
                d.line((u,b,nx,ny),JADE if k<4 else DEEP)
                if k%2==0: d.line([(u,b),(u-8,b-2),(u-13,b-12)],DEEP)
                u,b=nx,ny
    d.ellipse((451,77,569,195),outline="#438c80",width=2)
    d.ellipse((467,93,553,179),fill="#663693",outline=MINT,width=2)
    d.ellipse((477,90,559,172),fill=VOID)
    d.arc((464,90,556,182),85,190,JADE,width=2)
    for i in range(16):
        ang=tau*i/16
        d.line([(510+r*cos(ang),136+r*sin(ang)) for r in (57,69 if i%4==0 else 61)],JADE)
    light=np.asarray(lights,dtype=float)
    for blur,gain in ((4,.72),(15,.47)):
        field+=gain*np.asarray(lights.filter(ImageFilter.GaussianBlur(blur)))
    out=Image.fromarray(np.clip(field+light,0,255).astype("uint8"))
    save_png(out,ASSETS/"textures/environment/rift_sky.png")
    save_png(out.crop((0,0,w,h//2+24)),PREVIEWS/"rift_sky.png")


def build():
    names=(STONE,BRICK,PILLAR,GEM,ALTAR,PORTAL)
    files=[]
    for name in (STONE,BRICK,PILLAR,CAP,GEM):
        path=BLOCK/(name+".png")
        save_png(material(name),path)
        files.append(path)
    for name in names:
        ref="sincrown:block/"+name
        states={"":{"model":ref}}
        if name==PILLAR:
            states={"axis=y":{"model":ref},"axis=x":{"model":ref,"x":90,"y":90},"axis=z":{"model":ref,"x":90}}
        elif name==PORTAL:
            states={"axis=x":{"model":ref},"axis=z":{"model":ref,"y":90}}
        write_json(ASSETS/"blockstates"/(name+".json"),{"variants":states})
        write_json(ASSETS/"models/block"/(name+".json"),model(name))
        if name!=PORTAL: write_json(ASSETS/"models/item"/(name+".json"),{"parent":ref})
        if name not in (PORTAL,ALTAR):
            write_json(DATA/"loot_table/blocks"/(name+".json"),{"type":"minecraft:block","pools":[{
                "rolls":1,"entries":[{"type":"minecraft:item","name":"sincrown:"+name}],
                "conditions":[{"condition":"minecraft:survives_explosion"}]}]})
    pulses=[]
    for name in ("mirror_rift_key","shattered_mirror_core","hollow_mirror_shard","mirror_plate"):
        path=ITEM/(name+".png")
        write_json(ASSETS/"models/item"/(name+".json"),{"parent":"minecraft:item/generated",
                   "textures":{"layer0":"sincrown:item/"+name}})
        if name in ("mirror_plate","hollow_mirror_shard"):
            save_png(small(name=="mirror_plate"),path)
            files.append(path)
        else:
            frames=[icon(name=="mirror_rift_key",i/16) for i in range(16)]
            sprite_strip(path,frames,2)
            pulses.append(frames)
    for mob in ("mirror_sentinel","hollow_stalker"):
        write_json(ASSETS/"models/item"/(mob+"_spawn_egg.json"),{"parent":"minecraft:item/template_spawn_egg"})
    portal=[gate(i/16) for i in range(16)]
    sprite_strip(BLOCK/(PORTAL+".png"),portal,2)
    pulses.append(portal)
    board=Image.new("RGB",(672,468),VOID)
    for j,frames in enumerate(pulses):
        for i,k in enumerate((0,4,8,12)):
            im=frames[k]
            if j==2:
                im=Image.fromarray(np.tile(np.asarray(im),(2,2,1)))
            im=im.resize((128,128),Image.Resampling.NEAREST)
            board.paste(im,(18+i*168,14+156*j),im)
    save_png(board,PREVIEWS/"rift_pulses.png")
    sheet(files,PREVIEWS/"rift_materials.png")
    block_sheet(ASSETS,names,PREVIEWS/"rift_blocks.png")
    sky()
