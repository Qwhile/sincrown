"""Crimson Garden • quarried marble, thorn reliquaries, rose window and velvet sky."""
from itertools import product
from math import cos, sin, tau
import random

import numpy as np
from PIL import Image, ImageColor, ImageDraw, ImageFilter, ImageFont

from .common import ASSETS, PREVIEWS, save_png, write_json
from .envy import paper, cut
from .lust import (INK, PLUM, ROSE, PINK, MARBLE, VELVET, WINE, RUBY, BLUSH, STEEL,
                   PEWTER, PEARL, rose)
from .pixel_art import sprite_strip
from .preview_renderer import block_sheet, sheet

STONE, BRICKS, PILLAR, FRAME, CRYSTAL, ALTAR, PORTAL = BLOCKS = (
    'garden_stone', 'garden_bricks', 'garden_pillar', 'garden_frame',
    'garden_crystal', 'garden_summon_altar', 'garden_portal')
CAP = 'garden_pillar_top'
BLOCK = ASSETS/'textures/block'
ITEM = ASSETS/'textures/item'
FOG = '#391630'
GILT, GOLD, BRONZE = '#FFE2AE', '#D49972', '#834458'
AMETHYST, LILAC = '#756379', '#BCAABC'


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
        for y in (0,8):
            for i in range(16):
                x = (i+y)%16
                d.point((x,y),MARBLE if i>9 else PEARL)
                d.point((x,y+6),PEWTER)
                d.point((x,y+7),AMETHYST)
                if i in (0,15): d.line((x,y,x,y+6),MARBLE if not i else AMETHYST)
                j = min(i,15-i)
                if j < 6:
                    k = y+4-(j//2)
                    d.point((x,k),BRONZE if j<3 else PEWTER)
                    d.point((x,k+1),PINK)
                if j==1: d.point((x,y+3),WINE)
    elif name == PILLAR:
        for x,c in enumerate((AMETHYST,MARBLE,PEARL,PEWTER,STEEL,LILAC,MARBLE,PEARL,
                              MARBLE,PEWTER,AMETHYST,STEEL,MARBLE,LILAC,PEWTER,AMETHYST)):
            d.line((x,0,x,15),c)
        for y in (0,13):
            d.rectangle((0,y,15,y+2),PEWTER)
            d.line((0,y,14,y),MARBLE)
            d.line((1,y,5,y),PEARL)
            d.line((0,y+2,15,y+2),STEEL)
            for x in (2,7,8,13): d.point((x,y+1),GOLD)
        d.polygon([(7,2),(10,6),(8,12),(5,6)],PLUM,BRONZE)
        d.line([(6,6),(7,4),(8,5)],ROSE)
        d.line((7,5,7,8),PINK)
        d.line((8,7,8,9),RUBY)
        for x in (2,13): d.line([(x,3),(7 if x==2 else 8,9),(x,12)],PEWTER)
    elif name == CAP:
        for i,c in enumerate((AMETHYST,PEARL,PEWTER)):
            d.rectangle((i,i,15-i,15-i),outline=c)
        d.polygon([(7,2),(13,7),(8,13),(2,8)],LILAC,BRONZE)
        d.polygon([(7,4),(11,7),(8,11),(4,8)],PLUM,GILT)
        d.rectangle((7,7,8,8),ROSE)
        d.point((7,7),PINK)
    elif name == CRYSTAL:
        # Reflection planes: beveled pale lips, brilliant pink veins, plum refraction.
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
    # Forged wards, swept collar, a climbing stem and a live rose in an open bow.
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
    rose(d,21,10)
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
    rose(d,16,13)
    for x,y in ((7,13),(16,5),(24,13),(16,21)): d.point((x,y),GILT)
    star(d,*polar(10,frame),PINK)
    return cut(im)


def silk():
    im,d = paper(16)
    # Porcelain bobbin, diagonal over-winding and a frayed strand.
    d.polygon([(4,3),(11,3),(12,12),(3,12)],STEEL)
    for y in (1,12):
        d.rectangle((2,y,12,y+2),BRONZE)
        d.line((3,y,11,y),GILT)
        d.line((4,y,7,y),PEARL)
        d.line((3,y+1,11,y+1),GOLD)
    for x,c in enumerate((STEEL,LILAC,MARBLE,PEARL,MARBLE,LILAC,PEWTER,AMETHYST,STEEL),3):
        d.line((x,4,x,11),c)
    for y in (6,9,11):
        d.line((4,y,10,y-2),PEWTER)
        d.line((5,y-1,8,y-2),PEARL)
    d.line([(3,6),(11,9),(13,8),(14,10),(14,13)],WINE,2)
    d.line([(3,5),(11,8),(13,7),(14,9)],ROSE)
    d.line((4,6,6,7),PINK)
    d.point((14,13),BLUSH)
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
    elif name == CRYSTAL:
        # Four low outer petals, taller inner calyx, faceted central crystal.
        box(8,0,8,12,2,12,FRAME,CAP,[2,6,14,8])
        for i in (-1,1):
            box(8,2,8+5*i,6,4+i,2,CRYSTAL,CRYSTAL,[1,4,14,16])
            box(8,6+i,8+5*i,3,1,2,CRYSTAL,CRYSTAL,[5,1,10,4])
            box(8+5*i,2,8,2,4-i,6,CRYSTAL,CRYSTAL,[1,4,14,16])
            box(8+5*i,6-i,8,2,1,3,CRYSTAL,CRYSTAL,[5,1,10,4])
            for j in (-1,1):
                box(8+3*i,2,8+3*j,2,8+i+j,2,CRYSTAL)
        box(8,2,8,4,11,4,CRYSTAL,CRYSTAL,[3,3,12,16])
        box(8,13,8,2,3,2,CRYSTAL,CRYSTAL,[5,0,10,3])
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


def window():
    """Draw in the tangent plane. Iron tracery separates radially cut glass panes."""
    im = Image.new('RGB',(1024,1024))
    d = ImageDraw.Draw(im)
    def p(r,a): return round(512+r*cos(a)),round(512+r*sin(a))
    def ring(r): return (512-r,512-r,512+r,512+r)
    def circle(r,a,k,color,outline=INK):
        x,y = p(r,a)
        d.ellipse((x-k,y-k,x+k,y+k),color,outline,4)
    d.ellipse(ring(357),VELVET)
    for i in range(16):
        a = tau*i/16
        s = tau/32
        # Outer foil, lancet and tear-shaped pink pane with a divided spine.
        d.polygon([p(187,a),p(265,a-s),p(320,a-.13),p(348,a),p(320,a+.13),p(265,a+s)],WINE,INK,6)
        d.polygon([p(194,a),p(262,a-.138),p(300,a-.105),p(334,a),p(300,a+.105),p(262,a+.138)],ROSE,INK,6)
        d.polygon([p(201,a),p(269,a-.094),p(300,a),p(269,a+.094)],PINK,PLUM,5)
        d.line((p(201,a),p(332,a)),PLUM,5)
        circle(315,a+s,26,ROSE)
        circle(315,a+s,14,PINK)
        circle(282,a+s,7,GILT,PLUM)
        d.polygon([p(138,a),p(169,a-s),p(225,a-.085),p(249,a),p(225,a+.085),p(169,a+s)],RUBY,INK,5)
        circle(205,a,21,ROSE)
        circle(205,a,12,BLUSH)
        circle(177,a+s,11,GILT)
    for r,c,w in ((361,ROSE,5),(350,GILT,5),(342,INK,7),(167,PLUM,7),(159,BLUSH,4),(144,INK,6)):
        d.ellipse(ring(r),outline=c,width=w)
    # Nested, curling petal cups: dark inner folds and a rolled lip.
    def petal(r,a): return round(410+r*cos(a)),round(609+r*sin(a))
    for radius,count,angle in ((154,8,.1),(115,6,.54),(78,5,.03),(46,4,.55),(24,3,.72)):
        s = tau/count
        for i in range(count):
            a = i*s+angle
            points = [petal(r*radius,a+t*s) for r,t in ((.39,-.45),(.77,-.6),(.98,-.34),(1,.2),(.81,.5),(.46,.55))]
            d.polygon(points,ROSE if i%2 else WINE,INK,7)
            d.line(points[1:4],BLUSH,5)
            d.polygon([petal(r*radius,a+t*s) for r,t in ((.53,-.3),(.86,-.17),(.95,.16),(.61,.5))],PLUM)
    # The dark lunar limb eclipses part of the window, not its outer ironwork.
    eclipse = (380,30,1026,676)
    d.ellipse(eclipse,INK)
    d.arc(eclipse,83,197,BLUSH,8)
    d.arc(eclipse,113,170,PINK,5)
    lunar_mask = Image.new('L',im.size)
    ImageDraw.Draw(lunar_mask).ellipse(ring(362),255)
    im = Image.composite(im, Image.new("RGB",im.size), lunar_mask)
    d = ImageDraw.Draw(im)
    # Hanging faceted tear suspended from the crown, within the dark side of the moon.
    d.line((609,150,609,367),GOLD,3)
    for y in range(171,363,32):
        d.ellipse((603,y-6,615,y+6),BLUSH)
    d.polygon([(609,329),(642,409),(609,469),(576,409)],RUBY,BLUSH,4)
    d.polygon([(609,329),(609,415),(576,409)],ROSE)
    d.line([(586,403),(609,356),(609,452)],PINK,4)
    d.line((562,409,656,409),GILT,3)
    d.line((609,469,609,494),ROSE,3)
    d.ellipse((603,493,615,505),PINK)
    d.arc(ring(362),-21,9,ROSE,4)
    d.arc(ring(362),-125,-80,ROSE,4)
    # Two intertwined briers alternate over and under the window rim.
    for strand in (0,1):
        def radius(a): return 375+(28 if strand else -28)*sin(7*a+.32)+9*cos(13*a)
        points = [p(radius(a),a) for a in np.linspace(0,tau,901)]
        for color,w in ((ROSE,24),(INK,20),(PLUM,11)):
            d.line(points,color,w)
        for i in range(24):
            a = tau*(i+.44*strand)/24
            r = radius(a)
            sign = -1 if i%3==0 else 1
            length = 34+i*11%33
            tooth = [p(r-6*sign,a-.028),p(r+19*sign,a),p(r+sign*length,a-.039),
                     p(r+27*sign,a+.04),p(r-5*sign,a+.08)]
            d.polygon(tooth,INK)
            d.line(tooth[:3],BLUSH if i%2 else ROSE,4)
            d.line(tooth[2:],WINE,3)
            if i%4==2:
                leaf = [p(r,a),p(r+37,a+.017),p(r+63,a+.104),p(r+23,a+.09)]
                d.polygon(leaf,WINE,INK,4)
                d.line(leaf[:3],ROSE,4)
                d.line((leaf[0],leaf[2]),INK,5)
    for i in range(7):
        a = tau*i/7+.36
        circle(368,a,21,PLUM,BLUSH)
        circle(368,a,13,ROSE)
        d.polygon([p(340,a),p(370,a-.012),p(397,a),p(370,a+.012)],PINK)
    for r,c,w in ((442,PLUM,2),(450,WINE,2)):
        for i in range(7): d.arc(ring(r),i*360/7+6,i*360/7+40,c,w)
    return im.filter(ImageFilter.GaussianBlur(1.3))


def sky():
    w,h = 2048,1024
    a = np.linspace(0,tau,w,dtype=np.float32)[None,:]
    v = np.arange(h,dtype=np.float32)[:,None]/h
    rng = np.random.default_rng(961)
    # Periodic fractal filaments: velvet, soot and backlit plum clouds.
    dust = np.zeros((h,w),np.float32)
    for n in (4,8,16,32,64,128,256,512):
        layer = np.pad(rng.standard_normal((n,n*2),dtype=np.float32),2,mode="wrap")
        noise = Image.fromarray(layer).resize((w,h),Image.Resampling.BICUBIC,box=(2,2,n*2+2,n+2))
        dust += np.asarray(noise)*(4/n)**.55
    belt = v-.32+.069*np.sin(2*a+1)+.026*np.sin(5*a)+.024*dust
    field = np.empty((h,w,3),np.float32)
    field[:] = [16,8,28]
    field += np.exp(-(belt/.153)**2)[...,None]*[20,8,39]
    light = np.exp(-((belt+.055)/.064)**2)*np.maximum(0,dust+.9)**1.4
    field += light[...,None]*[18,3,8]
    field += np.exp(-((belt+.082)/.012)**2)[...,None]*[13,3,5]
    haze = np.exp(-((v-.645-.032*dust-.027*np.sin(3*a))/.096)**2)
    field += haze[...,None]*[43,12,41]
    stars = Image.new('RGB',(w,h))
    d = ImageDraw.Draw(stars)
    for i in range(5800):
        x,y = int(rng.integers(6,w-6)),int(rng.integers(32,842))
        color = (STEEL,PEWTER,PLUM,AMETHYST,WINE,RUBY)[i%6]
        d.point((x,y),color)
        if i%51==0:
            d.line((x,y-4,x,y+4),color)
            d.line((x-2,y,x+2,y),color)
            d.point((x,y),PINK)
    # Inverse gnomonic projection onto the actual equirectangular RiftSky dome.
    v0,v1,u0,u1 = 0,510,560,1488
    patch = np.s_[v0:v1,u0:u1]
    lat = (.5-v[v0:v1])*tau/2
    az = a[:,u0:u1]-tau/2
    el = .105*tau
    z = np.sin(lat)*sin(el)+np.cos(lat)*np.cos(az)*cos(el)
    scale = 775/np.maximum(.01,z)
    u = 512+np.sin(az)*np.cos(lat)*scale
    b = 512-(np.sin(lat)*cos(el)-np.cos(lat)*np.cos(az)*sin(el))*scale
    inside = (z>0)&(u>=0)&(u<1024)&(b>=0)&(b<1024)
    radius = np.hypot(u-512,b-512)
    aura = np.exp(-((radius-359)/124)**2)
    field[patch] += aura[...,None]*[74,7,18]
    pane = np.asarray(window())[b[inside].astype(int),u[inside].astype(int)]
    radiance = np.array(stars,dtype=np.float32)
    solid = pane.any(axis=1)
    radiance[patch][inside] = np.where(solid[:,None],pane*.83,radiance[patch][inside])
    field[patch][inside] *= np.where(solid[:,None],.15,1.)
    lights = Image.fromarray(radiance.astype('uint8'))
    for radius,gain in ((1.15,.41),(5,.39),(19,.29)):
        field += np.asarray(lights.filter(ImageFilter.GaussianBlur(radius)))*gain
    field += radiance
    fog = np.exp(-((v-.5)/.059)**2)[...,None]
    field *= 1-fog
    field += fog*ImageColor.getrgb(FOG)
    poles = np.clip(np.minimum(v,1-v-1/h)/.057,0,1)[...,None]
    field *= poles
    field += (1-poles)*ImageColor.getrgb(INK)
    field[:,-1] = field[:,0]
    im = Image.fromarray(np.clip(field,0,255).astype('uint8'))
    path = ASSETS/'textures/environment/garden_sky.png'
    save_png(im,path)
    write_json(path.with_suffix('.png.mcmeta'),{'texture':{'blur':True,'clamp':False}})
    save_png(im,PREVIEWS/'garden_sky.png')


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
    icons = {'porcelain_silk':silk(), 'porcelain_dancer_spawn_egg':egg(True), 'thorn_siren_spawn_egg':egg(False)}
    for name,icon in icons.items():
        path = ITEM/f'{name}.png'
        save_png(icon,path)
    for name in ('garden_key','vow_seal',*icons):
        write_json(ASSETS/'models/item'/f'{name}.json',{'parent':'minecraft:item/generated',
                   'textures':{'layer0':'sincrown:item/'+name}})
    board = Image.new('RGB',(672,646),VELVET)
    for row,(path,fn) in enumerate(((ITEM/'garden_key.png',key),(ITEM/'vow_seal.png',seal),
                                    (BLOCK/'garden_portal.png',portal))):
        frames = [fn(i) for i in range(16)]
        sprite_strip(path,frames,2)
        for col,k in enumerate((0,4,8,12)):
            im = frames[k]
            if fn == portal: im = Image.fromarray(np.tile(np.asarray(im),(2,2,1)))
            im = im.resize((128,128),Image.Resampling.NEAREST)
            board.paste(im,(18+168*col,14+156*row),im)
    for i,(name,icon) in enumerate(icons.items()):
        x = i*224+112
        scaled = icon.resize((128,128),Image.Resampling.NEAREST)
        board.paste(scaled,(x-64,480),scaled)
        ImageDraw.Draw(board).text((x,614),name,PINK,ImageFont.load_default(13),anchor='ma')
    save_png(board,PREVIEWS/'garden_pulses.png')
    block_sheet(ASSETS,BLOCKS,PREVIEWS/'garden_blocks.png')
    sheet(materials,PREVIEWS/'garden_materials.png',3)
    sky()


if __name__ == '__main__':
    build()
