"""Slumber: moonstone masonry, cloud banks and the stopped celestial escapement."""
from itertools import product
from math import cos, sin, tau
import random

import numpy as np
from PIL import Image, ImageColor, ImageDraw, ImageFilter

from .common import ASSETS, PREVIEWS, save_png, write_json
from .envy import paper, cut
from .pixel_art import VOID, SLATE, sprite_strip
from .preview_renderer import block_sheet, sheet
from .sloth import star as draw_star

# Keep the realm and its glow masks on the world palette, independent of HUD contrast.
SILVER, NIGHT, ICE, BLUE, DREAM = '#8C9BA5', '#1E3A5F', '#D6E4F0', '#6EC6FF', '#9B7EDE'


def star(d, x, y, color=BLUE):
    draw_star(d, x, y, color, ICE)

STONE, BRICK, PILLAR, FRAME, CRYSTAL, CLOUD, RISING, ALTAR, PORTAL = NAMES = (
    'slumber_stone', 'slumber_bricks', 'slumber_pillar', 'slumber_frame', 'slumber_crystal',
    'sleep_cloud', 'rising_cloud', 'slumber_summon_altar', 'slumber_portal')
TOP, CAP = 'slumber_stone_top', 'slumber_pillar_top'
BLOCK = ASSETS/'textures/block'
ITEM = ASSETS/'textures/item'


def blend(a, b, t):
    return tuple(round(i+(j-i)*t) for i,j in zip(ImageColor.getrgb(a), ImageColor.getrgb(b)))


SHADOW = blend(VOID, NIGHT, .45)
STEEL = blend(NIGHT, SILVER, .52)
INDIGO = blend(NIGHT, DREAM, .46)


def tile(name):
    rng = random.Random(name)
    im, d = paper(16)
    # Long cuts on the cliff face, broad low-contrast veins on the walking surface.
    for x,y in product(range(16), repeat=2):
        u,v = (x,y) if name == STONE else (y,x)
        grain = .038*cos(u*2.4 + v//6) + .028*sin(u*.8+v*.35) + rng.uniform(-.024,.024)
        tone = (.34 if name == TOP else .13) + grain + (15-x-y)*.004
        d.point((x,y), blend(NIGHT if name == TOP else SLATE, SILVER, tone))
    if name in (STONE, TOP):
        edge = STEEL if name == STONE else blend(SILVER, ICE, .14)
        d.line([(0,14),(0,0),(14,0)], edge)
        d.line([(0,15),(15,15),(15,0)], SHADOW)
        if name == STONE:
            for x,y,h in ((2,5,7),(4,1,7),(9,9,5),(12,2,10)):
                d.line((x,y,x,y+h),SLATE)
                d.line((x+1,y,x+1,y+h//2),blend(NIGHT,SILVER,.26))
            d.line((1,1,14,1),NIGHT)
        else:
            for x,y in ((2,2),(11,12)):
                d.line([(x,y+1),(x+1,y),(x+3,y)], STEEL)
                d.point((x,y), SILVER)
    elif name == BRICK:
        for y in (0,8):
            for i in range(16):
                x = (i+y)%16
                d.line((x,y,x,y+7),blend(NIGHT,SILVER,.14+.12*(1-i/15)+rng.uniform(-.04,.04)))
                d.point((x,y), STEEL)
                d.point((x,y+6), SHADOW)
                d.point((x,y+7), VOID)
                if i in (0,15):
                    d.line((x,y,x,y+6),STEEL if i == 0 else VOID)
                if i not in (0,15):
                    k = min(i,15-i)
                    d.point((x,y+max(1,5-k)), SILVER if k<5 else STEEL)
                    if k == 1: d.point((x,y+5),BLUE)
                if i in (7,8): d.point((x,y+2),SILVER)
    elif name == PILLAR:
        for x,c in enumerate((VOID,STEEL,SILVER,NIGHT,SHADOW,STEEL,NIGHT,SHADOW,
                              SHADOW,NIGHT,STEEL,SHADOW,SILVER,NIGHT,SHADOW,VOID)):
            d.line((x,0,x,15),c)
        for y in (0,13):
            d.rectangle((0,y,15,y+2),NIGHT)
            d.line((0,y,14,y),SILVER if y else STEEL)
            d.line((1,y,5,y),ICE)
            d.line((0,y+2,15,y+2),VOID)
            for x in (2,7,8,13): d.point((x,y+1),BLUE)
        d.line([(7,3),(5,7),(7,11),(8,11),(10,7),(8,3)],INDIGO)
        star(d,7,7)
        d.point((8,7),ICE)
    elif name == CRYSTAL:
        # Eight cuts of a star sapphire, each with a separate reflection plane.
        for x,y in product(range(16),repeat=2):
            u,v = x-7.5,y-7.5
            r,s = max(abs(u),abs(v)), min(abs(u),abs(v))
            front = (u if abs(u)>abs(v) else v)<0
            if r+s>10: color = NIGHT if front else SHADOW
            elif r+s>8: color = BLUE if front else INDIGO
            elif r>s*2+1: color = blend(BLUE,ICE,.45) if front else BLUE
            else: color = INDIGO if u*v<0 else STEEL
            if r+s<4 or (s<1 and r<6): color = ICE
            if r>7: color = STEEL if front else SHADOW
            d.point((x,y),color)
        d.line((1,5,5,1),ICE)
        d.line((10,14,14,10),DREAM)
    else:
        for i,c in enumerate((VOID, STEEL, SHADOW)):
            d.rectangle((i,i,15-i,15-i),outline=c)
        d.line([(1,10),(1,1),(11,1)],SILVER)
        for x,y in product((2,13),repeat=2): d.point((x,y),ICE)
        if name == FRAME:
            d.polygon([(7,1),(14,8),(8,14),(1,7)], SHADOW, INDIGO)
            d.line([(1,7),(7,1),(10,4)],BLUE)
            d.line([(4,4),(11,4),(8,8),(11,11),(4,11),(7,7),(4,4)],SILVER)
            d.line((6,5,9,5),BLUE)
            d.line([(6,10),(8,9),(9,10)],DREAM)
            d.point((7,7),ICE)
        elif name == ALTAR:
            d.ellipse((1,1,14,14),SHADOW,BLUE)
            d.arc((1,1,14,14),145,280,ICE)
            for i in range(12):
                a = tau*i/12
                d.point((round(7.5+5*cos(a)),round(7.5+5*sin(a))),ICE if i%3==0 else SILVER)
            d.line([(7,3),(7,8),(10,5)],ICE)
            d.line((7,8,5,10),DREAM)
            d.rectangle((7,7,8,8),BLUE)
        else:
            d.rectangle((4,4,11,11),NIGHT,SILVER)
            d.polygon([(7,4),(11,8),(8,11),(4,7)],SHADOW,STEEL)
            d.rectangle((7,7,8,8),BLUE)
    return im


def cloud(rising=False, tick=0):
    im, d = paper(16)
    # Wrapped, scalloped banks. The thin upper rim catches moonlight before the body.
    for x,y in product(range(16),repeat=2):
        tone = .34
        for cx,cy,r in ((3,2,5),(12,4,4),(1,10,4),(7,11,6),(13,15,3)):
            dx,dy = (x-cx+8)%16-8,(y-cy+8)%16-8
            if dx*dx+dy*dy <= r*r:
                tone = .72-.22*(dx+dy)/r+.04*cos(y*1.7+x*.73)
                if (dx-1)**2+(dy-1)**2>r*r: tone = 1.
        if rising:
            color = blend(NIGHT,BLUE,min(1,tone*.81))
            opacity = int(94+80*tone)
        else:
            color = blend(SILVER,ICE,min(1,tone))
            opacity = int(112+99*tone)
        d.point((x,y),color+(opacity,))
    if rising:
        for x,y in ((3,6),(11,14)):
            for dx,dy in ((-1,0),(1,0),(0,-1),(0,1),(0,2),(0,3)):
                d.point((x+dx,(y+dy-tick)%16),ImageColor.getrgb(DREAM if dy>1 else BLUE)+(216,))
            d.point((x,(y-tick)%16),ImageColor.getrgb(ICE)+(249,))
        for x,y in ((6,14),(9,4),(14,7),(1,12)):
            d.point((x,(y-tick)%16),ImageColor.getrgb(ICE)+(208,))
    return im


def portal(t):
    im, d = paper(16)
    for x,y in product(range(16),repeat=2):
        a,b = x*tau/16, (y/16+t)*tau
        wave = sin(2*a+.84*sin(b)) + .58*cos(3*a-2*b)+.27*sin(4*a+b)
        k = max(0,min(1,.5+.34*wave))
        color = blend(NIGHT,DREAM,k*2) if k<.5 else blend(DREAM,BLUE,2*k-1)
        d.point((x,y),color+(int(106+93*k),))
    for x,y in ((3,4),(12,11),(8,1),(5,13)):
        v = (y-round(16*t))%16
        if x in (3,12):
            for dx,dy in ((0,1),(0,-1),(1,0),(-1,0)):
                d.point((x+dx,(v+dy)%16),ImageColor.getrgb(BLUE)+(216,))
        d.point((x,v),ImageColor.getrgb(ICE)+(240,))
    return im


def key(t):
    im,d = paper()
    # Twin stepped wards, a silver spine and an open crescent bow.
    d.polygon([(2,25),(16,11),(20,15),(14,21),(17,24),(14,27),(11,24),
               (9,26),(11,28),(9,30),(5,26),(3,28),(1,26)],NIGHT,SILVER)
    d.line((2,25,16,11),ICE)
    d.line((3,26,17,12),BLUE)
    d.line([(11,23),(13,21),(16,24),(14,26)],DREAM)
    d.line((5,25,9,29),ICE)
    for x in (11,14):
        d.line((x,25-x,x+6,31-x),SILVER,2)
        d.line((x,24-x,x+6,30-x),ICE)
        d.point((x+3,28-x),BLUE)
    d.ellipse((12,2,29,19),INDIGO,SILVER)
    d.arc((12,2,29,19),135,278,ICE,2)
    d.arc((13,3,28,18),65,212,BLUE,2)
    d.ellipse((17,1,30,14),(0,0,0,0))
    d.arc((17,1,30,14),26,161,NIGHT)
    d.polygon([(23,3),(25,7),(29,8),(25,10),(23,15),(21,10),(18,8),(21,7)],BLUE)
    d.line((23,5,23,11),ICE)
    d.line((21,8,25,8),ICE)
    for x,y in ((14,9),(17,14),(23,17),(27,14)): d.point((x,y),ICE)
    a = tau*(.12+.61*(.5+.5*cos(t*tau)))
    star(d,round(21+8*cos(a)),round(10+8*sin(a)),BLUE if t<.5 else DREAM)
    return cut(im)


def seal(t):
    im,d = paper()
    def polar(radius,turn):
        return round(15.5+radius*cos(turn*tau)),round(15.5+radius*sin(turn*tau))
    rim = [polar(r,(i+offset)/12) for i in range(12)
           for r,offset in ((12,-.38),(14.5,-.24),(14.5,.24),(12,.38))]
    d.polygon(rim,STEEL,SILVER)
    for a,b in zip(rim,rim[1:]+rim[:1]):
        if sum(a)<29: d.line((a,b),ICE)
        if sum(a)>37: d.line((a,b),NIGHT)
    d.ellipse((4,4,27,27),SHADOW,NIGHT)
    d.arc((4,4,27,27),138,310,BLUE)
    for i in range(12):
        d.line((polar(9 if i%3==0 else 10,i/12),polar(11,i/12)), ICE if not i%3 else SILVER)
    # Detached end of the mainspring and a stationary pair of hands.
    spring = [polar(8-i*.05,.78+i/56) for i in range(105)]
    d.line(spring,INDIGO,2)
    d.line(spring[:54],DREAM)
    d.line([(17,7),(18,4),(16,2)],VOID,2)
    d.line([(17,7),(19,4),(17,2)],BLUE)
    d.line([(10,10),(16,16),(21,13)],NIGHT,3)
    d.line([(10,10),(16,16),(21,13)],ICE)
    d.line((16,16,13,21),BLUE)
    d.polygon([(16,13),(19,16),(16,19),(13,16)],DREAM,NIGHT)
    d.point((16,16),ICE)
    d.arc((5,5,26,26),360*t,360*t+32,BLUE,2)
    star(d,*polar(11,t),BLUE)
    return cut(im)


def model(name):
    parts = []
    def box(x,y,z,w,h,depth,side,cap=None,uv=None):
        faces = {}
        for f in ('up','down','north','south','east','west'):
            horizontal = f in ('up','down')
            tex = cap if cap and horizontal else side
            region = uv if uv and (not horizontal or not cap) else [0,0,16,16]
            faces[f] = {'texture':'#'+tex,'uv':region}
        parts.append({'from':[x-w/2,y,z-depth/2], 'to':[x+w/2,y+h,z+depth/2], 'faces':faces})
    if name == ALTAR:
        # A bell suspended between four pilasters below the clock face.
        box(8,0,8,16,2,16,PILLAR,CAP,[0,0,16,2])
        box(8,2,8,14,1,14,CRYSTAL,CAP,[2,6,14,7])
        for x,z in product((2.5,13.5),repeat=2):
            box(x,3,z,3,8,3,PILLAR,CAP,[5,2,11,14])
        box(8,3,8,2,2,2,CRYSTAL,uv=[3,6,6,9])
        box(8,5,8,8,1,8,CRYSTAL,CAP,[2,6,14,7])
        for y,w,h in ((6,7,2),(8,5,2),(10,3,1)):
            box(8,y,8,w,h,w,PILLAR,CAP,[1,4,6,6])
        box(8,11,8,14,1,14,CRYSTAL,CAP,[2,6,14,7])
        box(8,12,8,16,2,16,PILLAR,ALTAR,[0,0,16,2])
        for x,z in product((1,15),repeat=2):
            box(x,14,z,2,2,2,CRYSTAL,uv=[3,6,6,9])
    elif name == PORTAL:
        box(8,0,8,16,16,2,name)
        parts[0].update(shade=False,faces={f:parts[0]['faces'][f] for f in ('north','south')})
    else:
        box(8,0,8,16,16,16,name,{STONE:TOP,PILLAR:CAP}.get(name))
        for f,face in parts[0]['faces'].items(): face['cullface'] = f
        if name == CRYSTAL: parts[0]['shade'] = False
    materials = {f['texture'][1:] for part in parts for f in part['faces'].values()}
    textures = {key:'sincrown:block/'+key for key in sorted(materials)}
    textures['particle'] = 'sincrown:block/'+name
    result = {'parent':'minecraft:block/block','textures':textures,'elements':parts}
    if name in (CLOUD,RISING,PORTAL): result.update(render_type='minecraft:translucent',ambientocclusion=False)
    if name == CRYSTAL: result['ambientocclusion'] = False
    return result


def dial():
    """Draw the clock on its own tangent plane, prior to spherical projection."""
    im = Image.new('RGB',(512,512))
    d = ImageDraw.Draw(im)
    def point(r,turn):
        return round(256+r*sin(tau*turn)),round(256-r*cos(tau*turn))
    def ring(r):
        return (256-r,256-r,256+r,256+r)
    for r,c,w in ((222,NIGHT,2),(204,INDIGO,2),(197,NIGHT,3),(159,STEEL,2),
                  (154,NIGHT,3),(131,NIGHT,1),(91,INDIGO,1),(64,NIGHT,2)):
        d.ellipse(ring(r),outline=c,width=w)
    for i in range(60):
        a = i/60
        if i%5:
            d.line((point(185,a),point(193,a)),STEEL,2)
            continue
        d.arc(ring(205),a*360+6,a*360+24,BLUE,3)
        d.polygon([point(154,a),point(181,a-.005),point(216,a),point(181,a+.005)],BLUE)
        d.line((point(171,a),point(195,a)),ICE,2)
        d.line((point(91,a),point(127,a+1/12),point(91,a+1/6)),NIGHT,2)
        u,v = point(132,a)
        d.ellipse((u-4,v-4,u+4,v+4),DREAM if i%15 else ICE)
        if i%15==0:
            d.polygon([point(211,a),point(221,a-.007),point(247,a),point(221,a+.007)],ICE)
    # A crescent phase indicator above the arbor.
    d.ellipse((230,158,282,210),DREAM)
    d.ellipse((242,151,291,200),'black')
    d.arc((230,158,282,210),105,245,ICE,3)
    for turn,length,width,c in ((-.152,122,9,DREAM),(.145,176,6,BLUE)):
        d.polygon([point(length,turn),point(length*.76,turn-.014),point(26,turn-.017),
                   point(25,turn+.5),point(26,turn+.017),point(length*.76,turn+.014)],c,ICE,2)
        d.line((point(5,turn),point(length-16,turn)),ICE,width//3)
    d.line((256,256,256,470),BLUE,2)
    d.polygon([(256,353),(268,384),(256,414),(244,384)],INDIGO,BLUE,2)
    d.ellipse(ring(21),NIGHT,ICE,3)
    d.polygon([(256,237),(273,256),(256,275),(239,256)],BLUE)
    d.ellipse(ring(6),ICE)
    return im.filter(ImageFilter.GaussianBlur(.85))


def sky():
    w,h = 1024,512
    y,x = np.mgrid[:h,:w]
    a,v = tau*x/(w-1),y/(h-1)
    rng = np.random.default_rng(2816)
    # Periodic fractal dust folded along a tilted galactic plane.
    dust = np.zeros((h,w))
    for n in (4,8,16,32,64,128,256):
        grid = np.pad(rng.normal(size=(n,2*n)).astype('float32'),2,mode='wrap')
        layer = Image.fromarray(grid).resize((w,h),Image.Resampling.BICUBIC,box=(2,2,n*2+2,n+2))
        dust += np.asarray(layer)*(4/n)**.47
    belt = v-.301+.055*np.sin(3*a+.8)+.026*np.sin(5*a)+.021*dust
    mist = np.exp(-(belt/.112)**2)
    filaments = np.exp(-(belt/.036)**2)*np.maximum(0,dust+.75)**1.4
    field = np.array(ImageColor.getrgb(VOID))+mist[...,None]*[8,21,46]
    field += filaments[...,None]*[10,19,28]
    field += (np.exp(-((belt+.06)/.076)**2)*np.maximum(0,1.1-dust))[...,None]*[12,6,24]
    field += (np.exp(-((v-.65+.032*dust+.022*np.cos(4*a))/.088)**2))[...,None]*[16,22,44]
    stars = Image.new('RGB',(w,h))
    d = ImageDraw.Draw(stars)
    for i in range(2100):
        u,b = int(rng.integers(2,w-2)),int(rng.integers(21,410))
        tone = (NIGHT,STEEL,STEEL,INDIGO,SILVER,BLUE)[i%6]
        d.point((u,b),tone)
        if i%53==0: star(d,u,b,tone)
    for path in ([(24,145),(78,113),(126,120),(157,94),(201,121),(169,153),(126,120)],
                 [(245,163),(292,182),(307,147),(354,109),(375,140),(307,147)],
                 [(650,129),(692,106),(739,135),(781,117),(792,157),(739,135),(719,181)],
                 [(821,137),(870,98),(894,120),(931,110),(968,157),(894,120)]):
        d.line(path,NIGHT)
        for i,(u,b) in enumerate(path):
            star(d,u,b,BLUE if i%2 else DREAM)
            if i==1: d.ellipse((u-6,b-6,u+6,b+6),outline=STEEL)
    # Inverse gnomonic projection prevents a flattened dial when seen in RiftSky.
    lat = (.5-v)*tau/2
    el = .104*tau
    z = np.sin(lat)*sin(el)-np.cos(lat)*np.cos(a)*cos(el)
    scale = 450/np.maximum(.01,z)
    u = 256-np.sin(a)*np.cos(lat)*scale
    b = 256-(np.sin(lat)*cos(el)+np.cos(lat)*np.cos(a)*sin(el))*scale
    inside = (z>0)&(u>=0)&(u<512)&(b>=0)&(b<512)
    radius = np.hypot(u-256,b-256)
    shade = (z>0)*np.clip((233-radius)/55,0,1)
    radiance = np.asarray(stars)*(1-.9*shade[...,None])
    clock = np.asarray(dial())[b[inside].astype(int),u[inside].astype(int)]
    radiance[inside] = np.maximum(radiance[inside],clock*.72)
    field *= 1-.6*shade[...,None]
    field += (np.exp(-((radius-200)/36)**2)*(z>0))[...,None]*[12,24,41]
    sources = Image.fromarray(radiance.astype('uint8'))
    for blur,gain in ((1.2,.96),(5,1.05),(16,.71)):
        field += np.asarray(sources.filter(ImageFilter.GaussianBlur(blur)))*gain
    field += radiance
    fog = np.exp(-((y-256)/36)**2)[...,None]
    field = field*(1-fog)+fog*ImageColor.getrgb(NIGHT)
    poles = np.clip(np.minimum(y,h-1-y)/31,0,1)[...,None]
    field = field*poles+(1-poles)*ImageColor.getrgb(VOID)
    field[:,-1] = field[:,0]
    im = Image.fromarray(np.clip(field,0,255).astype('uint8'))
    path = ASSETS/'textures/environment/slumber_sky.png'
    save_png(im,path)
    write_json(path.with_suffix('.png.mcmeta'),{'texture':{'blur':True,'clamp':False}})
    save_png(im,PREVIEWS/'slumber_sky.png')


def build():
    materials = []
    for name in (STONE,TOP,BRICK,PILLAR,CAP,FRAME,CRYSTAL,CLOUD,ALTAR):
        path = BLOCK/f'{name}.png'
        save_png(cloud() if name==CLOUD else tile(name),path)
        materials.append(path)
    for name in NAMES:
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
    for name in ('slumber_key','clockwork_seal'):
        write_json(ASSETS/'models/item'/f'{name}.json',{'parent':'minecraft:item/generated',
                   'textures':{'layer0':'sincrown:item/'+name}})
    for mob in ('clockwork_dreamkeeper','veil_dreamweaver'):
        write_json(ASSETS/'models/item'/f'{mob}_spawn_egg.json',{'parent':'minecraft:item/template_spawn_egg'})
    board = Image.new('RGB',(672,624),SLATE)
    for row,(path,frames) in enumerate(((ITEM/'slumber_key.png',[key(i/16) for i in range(16)]),
                                        (ITEM/'clockwork_seal.png',[seal(i/16) for i in range(16)]),
                                        (BLOCK/f'{RISING}.png',[cloud(True,i) for i in range(16)]),
                                        (BLOCK/f'{PORTAL}.png',[portal(i/16) for i in range(16)]))):
        sprite_strip(path,frames,2)
        for col,k in enumerate((0,4,8,12)):
            im = frames[k]
            if row>=2: im = Image.fromarray(np.tile(np.asarray(im),(2,2,1)))
            im = im.resize((128,128),Image.Resampling.NEAREST)
            board.paste(im,(18+168*col,14+156*row),im)
    save_png(board,PREVIEWS/'slumber_pulses.png')
    block_sheet(ASSETS,NAMES,PREVIEWS/'slumber_blocks.png')
    sheet(materials,PREVIEWS/'slumber_materials.png',3)
    sky()


if __name__ == '__main__':
    build()
