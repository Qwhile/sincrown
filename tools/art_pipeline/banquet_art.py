"""Honey glass, carved ribs and an eclipsed night sky."""
from itertools import product
from math import sin, cos, tau
import random
import numpy as np
from PIL import Image, ImageColor, ImageDraw, ImageFilter
from .common import ASSETS, PREVIEWS, save_png, write_json
from .gluttony import maw as coal
from .pixel_art import outline as finish
INK, ROCK, IRON, VIOLET = '#1A110B','#51250C','#965321','#361B27'
LAVA, RED, ASH, WHITE, STEEL, EDGE, HOT = '#A3471A','#E88530','#FFDE99','#FFF0B5','#B46E27','#DA9E5A','#FFC557'
from .pixel_art import sprite_strip
from .preview_renderer import block_sheet, sheet
from .structure_builder import DATA

FRAME, BRICK, PILLAR, GEM, ALTAR, PORTAL = NAMES = ('banquet_frame','banquet_bricks','banquet_pillar',
    'amber_honey_cluster','feast_summon_altar','banquet_portal')
CAP = 'banquet_cap'


def tile(name):
    rng=random.Random(name)
    im=Image.new('RGBA',(16,16),INK)
    d=ImageDraw.Draw(im)
    for x,y in product(range(16),repeat=2):
        c=rng.choice((ROCK,ROCK,'#38242b','#271d25'))
        if name==BRICK:
            a,b=(x+y//5*4)%8,y%5
            if y==15 or b==4 or a==7: c=INK
            elif not a or not b: c=rng.choice((IRON,IRON,STEEL))
            elif a==6 or b==3: c=VIOLET
            if b==4 and (a+x*y)%7<2:c=rng.choice((LAVA,RED))
        if name==GEM:
            c=(LAVA,RED,HOT,ASH,RED,LAVA,VIOLET,RED,HOT,RED,LAVA,LAVA,ASH,HOT,RED,VIOLET)[x]
            if y==0 or x+y in (6,18):c=WHITE
            if y>11+x%3:c=LAVA if x%3 else VIOLET
        d.point((x,y),c)
    if name==PILLAR:
        for x in (0,4,8,12):
            d.line((x,0,x,15),STEEL);d.line((x+3,0,x+3,15),INK)
        for y in (1,12):
            d.rectangle((0,y,15,y+2),IRON);d.line((0,y,15,y),EDGE)
            for x in (2,12):d.point((x,y+1),HOT)
        d.line([(6,4),(8,7),(6,9),(7,11)],RED,2);d.point((7,7),WHITE)
    if name in (CAP,FRAME,ALTAR):
        for i,col in enumerate((INK,STEEL,IRON,INK)):
            d.rectangle((i,i,15-i,15-i),outline=col)
        for x,y in product((2,13),repeat=2):d.point((x,y),EDGE)
        if name==FRAME:
            for x,s in ((4,1),(11,-1)):
                d.line([(x,4),(x+s,8),(x+s*3,11)],RED,2)
                d.line((x,4,x+s,7),ASH)
            coal(d,8,7,2)
        elif name==ALTAR:
            for x,y in ((5,5),(10,5),(8,10)):coal(d,x,y,2)
        else:
            d.rectangle((5,5,10,10),VIOLET,IRON);coal(d,7,7,2)
    return im


def icon(name,t=0):
    key=name=='banquet_key'
    im=Image.new('RGBA',(32,32) if key else (16,16));d=ImageDraw.Draw(im)
    if key:
        d.polygon([(2,25),(19,8),(24,13),(13,24),(15,26),(12,29),(10,27),(7,30)],IRON,STEEL)
        d.line((3,25,20,8),ASH,2);d.line((5,26,19,12),RED,2)
        for x in (6,11):d.line((x,29-x,x+4,33-x),EDGE,2)
        d.polygon([(11,9),(14,3),(18,9),(25,13),(29,10),(27,19),(21,21)],ROCK,STEEL,2)
        d.line((12,8,23,19),ASH);d.line((14,6,25,17),RED,2)
        coal(d,22,10,7)
        x,y=round(22+6*cos(t*tau)),round(10+6*sin(t*tau))
        d.line((x,y-2,x,y+2),WHITE);d.line((x-1,y,x+1,y),WHITE)
    elif name=='feast_seal':
        d.polygon([(7,1),(13,4),(12,11),(7,14),(2,10),(1,4)],VIOLET,STEEL)
        d.line([(2,4),(7,1),(12,4)],ASH);d.line([(4,5),(7,11),(10,5)],RED,2)
        coal(d,7,6,3);d.point((7,10),HOT)
    elif name=='gilded_marrow_ingot':
        d.polygon([(1,8),(10,3),(14,5),(14,9),(6,13),(1,11)],IRON,ROCK)
        d.polygon([(1,8),(10,3),(14,5),(6,10)],STEEL,ASH)
        d.line([(2,10),(6,12),(13,8)],RED);d.line([(7,5),(9,7),(8,9),(9,11)],LAVA)
        d.point((8,7),HOT);d.point((5,9),WHITE)
    else:
        d.polygon([(1,8),(4,3),(8,4),(10,1),(14,6),(12,12),(6,14),(2,12)],ROCK,IRON)
        d.line([(2,8),(5,4),(8,5)],EDGE);d.line([(10,3),(8,8),(3,10)],RED,2)
        d.line([(9,7),(11,9),(10,12)],HOT);d.point((8,7),WHITE)
    return finish(im,INK)


def gate(t):
    im=Image.new('RGBA',(16,16));colors=list(map(ImageColor.getrgb,(INK,VIOLET,LAVA,RED,HOT,ASH)))
    for x,y in product(range(16),repeat=2):
        a,b=tau*x/16,tau*(y/16-t)
        f=.41+.24*cos(3*a+.62*sin(b))+.18*sin(5*a-b)+.14*sin(a+b)+.08*cos(4*a+2*b)
        k=max(0,min(5,int(f*6)));im.putpixel((x,y),colors[k]+(97+26*k,))
    return im


def model(name):
    parts=[]
    def box(x,y,z,w,h,d,mat,cap=None):
        faces={}
        for f in ('up','down','north','south','east','west'):
            tex=cap if cap and f in ('up','down') else mat
            a,b=(d if f in ('east','west') else w),(d if f in ('up','down') else h)
            uv=[0,0,16,16] if min(a,b)>5 else [1,0,min(a+1,16),b]
            if tex==GEM and b<=5:uv=[2,7,min(16,2+a),7+b]
            if tex==GEM and b>5:uv=[0,0,16,16]
            faces[f]={'texture':'#'+tex,'uv':uv}
        parts.append({'from':[x-w/2,y,z-d/2],'to':[x+w/2,y+h,z+d/2],'faces':faces})
    if name==GEM:
        box(8,0,8,12,2,12,BRICK)
        for x,z,w,h in ((7,8,5,16),(12,7,3,11),(4,4,3,8),(10,12,3,7),(4,11,2,6)):
            box(x,2,z,w,h-5,w,GEM);box(x,h-3,z,w-1,2,w-1,GEM);box(x,h-1,z,1,1,1,GEM)
    elif name==ALTAR:
        for y,w,h,mat in ((0,16,2,BRICK),(2,14,1,GEM),(3,11,2,FRAME),(5,7,4,PILLAR),(9,12,2,FRAME),(11,16,2,ALTAR)):
            box(8,y,8,w,h,w,mat,ALTAR if y==11 else CAP)
        for i in range(8):
            a=tau*i/8
            box(round(8+6*cos(a)),13,round(8+6*sin(a)),2,3,2,GEM)
    elif name==PORTAL:
        box(8,0,8,16,16,2,name)
        parts[0].update(shade=False,faces={f:parts[0]['faces'][f] for f in ('north','south')})
    else:
        box(8,0,8,16,16,16,name,CAP if name==PILLAR else None)
        for f,face in parts[0]['faces'].items(): face['cullface']=f
    mats=sorted({f['texture'][1:] for part in parts for f in part['faces'].values()})
    result={'parent':'minecraft:block/block','textures':{k:'sincrown:block/'+k for k in mats},'elements':parts}
    result['textures']['particle']='sincrown:block/'+name
    if name==PORTAL:result.update(render_type='minecraft:translucent',ambientocclusion=False)
    return result


def sky():
    rng=random.Random(421)
    y,x=np.mgrid[:512,:1024];a=tau*x/1023;v=y/512
    dust=sum(np.sin(a*i+2*np.sin(v*i*.86+i)+rng.random()*tau)/i**.27 for i in (4,7,12,23,39,71,125,236))
    belt=np.exp(-((v-.29-.068*np.sin(2*a)-.022*dust)/.088)**2)
    heat=np.maximum(0,dust+.42)**2*belt
    field=np.array([17,8,15])+belt[...,None]*[49,4,8]+heat[...,None]*[48,13,4]
    sparks=Image.new('RGB',(1024,512));d=ImageDraw.Draw(sparks)
    for i in range(1650):
        u,vv=rng.randrange(16,1008),rng.randrange(27,250)
        tone=rng.choice((LAVA,RED,RED,HOT,ASH))
        if i%7==0:
            h=rng.randint(3,20);d.line((u,vv,u+h*.32,vv-h),LAVA);d.line((u,vv,u+1,vv-3),RED)
        d.point((u,vv),tone)
    for blur,power in ((2,1.3),(8,1.8)):
        field+=np.asarray(sparks.filter(ImageFilter.GaussianBlur(blur)))*power
    field+=np.asarray(sparks)
    # Ember haze under the maw's celestial seat; the shader lenses it into the photon ring.
    u,v=(x-512),(y-128)
    seat=np.exp(-(u/150)**2-(v/92)**2)
    swirl=np.maximum(0,dust+.25)
    field+=seat[...,None]*(swirl[...,None]*[14,5,2]+[3,1,3])
    fog=np.exp(-((y-256)/42)**2)[...,None]
    field=field*(1-fog)+fog*[81,37,12]
    field[:28]=[17,8,15]+(field[:28]-[17,8,15])*(y[:28]/28)[...,None]
    field[:,-1]=field[:,0]
    im=Image.fromarray(np.clip(field,0,255).astype('uint8'))
    save_png(im,ASSETS/'textures/environment/banquet_sky.png')
    save_png(im.crop((0,0,1024,288)),PREVIEWS/'banquet_sky.png')
    maw_noise()
    for name in ('banquet_sky', 'banquet_maw_noise'):
        write_json(ASSETS/'textures/environment'/f'{name}.png.mcmeta',
                   {'texture': {'blur': True, 'clamp': False}})


def _periodic_value(size,cells,seed):
    cy,cx=(cells,cells) if isinstance(cells,int) else cells
    rng=np.random.default_rng(seed);g=rng.random((cy,cx))
    ty=(np.arange(size)+.5)/size*cy;tx=(np.arange(size)+.5)/size*cx
    y0=np.floor(ty).astype(int);x0=np.floor(tx).astype(int)
    fy=ty-y0;fx=tx-x0;fy=fy*fy*(3-2*fy);fx=fx*fx*(3-2*fx)
    y1=(y0+1)%cy;x1=(x0+1)%cx;y0%=cy;x0%=cx
    a=g[np.ix_(y0,x0)];b=g[np.ix_(y0,x1)];c=g[np.ix_(y1,x0)];e=g[np.ix_(y1,x1)]
    top=a+(b-a)*fx[None,:];bot=c+(e-c)*fx[None,:]
    return top+(bot-top)*fy[:,None]


def _fbm(size,base,octaves,seed,ridged=False,aspect=1):
    total=np.zeros((size,size));amp=1.0;norm=0.0
    for k in range(octaves):
        n=_periodic_value(size,(base*2**k,base*2**k*aspect),seed+k*17)
        if ridged:n=1.0-np.abs(2.0*n-1.0)
        total+=n*amp;norm+=amp;amp*=0.5
    return total/norm


def maw_noise():
    '''Tileable 256 RGBA noise for the maw shader: R clouds, G ridges, B grain, A slime strands.'''
    size=256
    ch=[_fbm(size,4,5,11),_fbm(size,3,4,23,ridged=True),_fbm(size,32,3,37),
        .62*_fbm(size,3,3,51,aspect=7)+.38*_fbm(size,5,3,67,ridged=True,aspect=5)]
    planes=[]
    for c in ch:
        lo,hi=np.percentile(c,1),np.percentile(c,99)
        planes.append(np.clip((c-lo)/(hi-lo),0,1))
    save_png(Image.fromarray((np.stack(planes,-1)*255).astype('uint8')),
             ASSETS/'textures/environment/banquet_maw_noise.png')
    board=Image.new('RGB',(size*4+36,size),(10,13,16))
    for i,c in enumerate(planes):
        board.paste(Image.fromarray((c*255).astype('uint8')).convert('RGB'),(i*(size+12),0))
    save_png(board,PREVIEWS/'banquet_maw_noise.png')


def build():
    files=[]
    for name in (*NAMES[:-1],CAP):
        path=ASSETS/'textures/block'/(name+'.png');save_png(tile(name),path);files.append(path)
    for name in NAMES:
        ref='sincrown:block/'+name
        states={'':{'model':ref}}
        if name==PILLAR:states={'axis=y':{'model':ref},'axis=x':{'model':ref,'x':90,'y':90},'axis=z':{'model':ref,'x':90}}
        if name==PORTAL:states={'axis=x':{'model':ref},'axis=z':{'model':ref,'y':90}}
        write_json(ASSETS/'blockstates'/(name+'.json'),{'variants':states})
        write_json(ASSETS/'models/block'/(name+'.json'),model(name))
        if name!=PORTAL:write_json(ASSETS/'models/item'/(name+'.json'),{'parent':ref})
        if name not in (PORTAL,ALTAR):
            write_json(DATA/'loot_table/blocks'/(name+'.json'),{'type':'minecraft:block','pools':[{
                'rolls':1,'entries':[{'type':'minecraft:item','name':'sincrown:'+name}],
                'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    for name in ('banquet_key','honey_chitin','gilded_marrow_ingot','feast_seal'):
        path=ASSETS/'textures/item'/(name+'.png')
        write_json(ASSETS/'models/item'/(name+'.json'),{'parent':'minecraft:item/generated','textures':{'layer0':'sincrown:item/'+name}})
        if name!='banquet_key':save_png(icon(name),path);files.append(path)
    for mob in ('honeycomb_grub','maw_attendant'):
        write_json(ASSETS/'models/item'/(mob+'_spawn_egg.json'),{'parent':'minecraft:item/template_spawn_egg'})
    board=Image.new('RGB',(672,312),INK)
    for j,ref in enumerate(('item/banquet_key','block/banquet_portal')):
        frames=[gate(i/16) if j else icon('banquet_key',i/16) for i in range(16)]
        sprite_strip(ASSETS/'textures'/(ref+'.png'),frames,2)
        for i,k in enumerate((0,4,8,12)):
            im=Image.fromarray(np.tile(np.asarray(frames[k]),(2,2,1))) if j else frames[k]
            im=im.resize((128,128),Image.Resampling.NEAREST);board.paste(im,(18+i*168,14+156*j),im)
    save_png(board,PREVIEWS/'banquet_pulses.png')
    block_sheet(ASSETS,NAMES,PREVIEWS/'banquet_blocks.png')
    sheet(files,PREVIEWS/'banquet_materials.png',3)
    sky()
