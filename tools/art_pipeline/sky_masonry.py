"""Camera-centred masonry. Local -Z points at the existing celestial landmark."""
from math import atan2, cos, sin, hypot, tau, pi
from random import Random
from struct import pack

import numpy as np
from PIL import Image, ImageDraw
from .common import ASSETS, PREVIEWS, save_png

def faces(blocks, palette):
    rng = Random(37)
    # Rays from the origin only cross cells in increasing Manhattan distance.
    # Reverse order gives correct occlusion with Minecraft sky depth writes off.
    for p in sorted(blocks, key=lambda v: sum(map(abs,v)), reverse=True):
        x,y,z = p
        mat = blocks[p]
        value = rng.uniform(.85,1.08) * (1 if mat>=3 else .88+.14*(y-x)/100)
        for axis, coord in enumerate(p):
            if not coord: continue
            sign = 1 if coord>0 else -1
            other = list(p)
            other[axis] -= sign
            if tuple(other) in blocks: continue
            shade = (.54 if x<0 else 1.21, .48 if y>0 else 1.29, 1)[axis]
            color = tuple(min(255, round(c*shade*value)) for c in palette[mat])
            corners = []
            for i,j in [(-1,-1),(1,-1),(1,1),(-1,1)]:
                v = [2*x,2*y,2*z]
                v[axis] -= sign
                v[(axis+1)%3] += i
                v[(axis+2)%3] += j
                corners.append(tuple(v))
            yield corners, color


def preview(name, elevation, mesh, size=1440):
    env = ASSETS/'textures/environment'
    def texture(key): return Image.open(env/(key+'.png')).convert('RGBA')
    sky = texture(name+'_sky')
    f = size*.51
    y,x = np.mgrid[:size,:size]
    x,y = (x-size/2)/f, (size/2-y)/f
    e = elevation*pi/180
    lat = np.arctan2(sin(e)+y*cos(e), np.hypot(x,cos(e)-y*sin(e)))
    yaw = {'treasury':0, 'fissure':.75}.get(name,.5)
    u = (yaw+np.arctan2(x,cos(e)-y*sin(e))/tau)%1
    im = Image.fromarray(np.asarray(sky)[((.5-lat/pi)*sky.height).astype(int), (u*sky.width).astype(int)])
    def overlay(pic, half):
        width = 2*round(half*f)
        h = round(width*pic.height/pic.width)
        im.alpha_composite(pic.resize((width,h)), ((size-width)//2,(size-h)//2))
    if name=='fissure':
        overlay(texture('fissure_eclipse'),45/46)
    draw = ImageDraw.Draw(im)
    for corners, color in mesh:
        draw.polygon([(size/2+f*x/z,size/2-f*y/z) for x,y,z in corners],color)
    if name == 'treasury':
        # Snapshot of the animated tribute at tick zero (TreasurySky.drawTribute).
        for i in range(48):
            t = i*.618034%1
            phase = i*1.137+7*t
            cx = size/2+f*sin(phase)*(21-15*t)/80
            cy = size/2+f*(86-76*t)/80
            w = f*(1.2+i%4*.35)*min(1,8*t,7*(1-t))/80
            h = w*(.15+.75*abs(cos(phase*2)))
            for dy,fill in [(w*.32,'#a7561d'),(0,'#ffcb49')]:
                draw.rectangle((cx-w,cy-h+dy,cx+w,cy+h+dy),fill)
                draw.rectangle((cx-.66*w,cy-h*1.25+dy,cx+.66*w,cy+h*1.25+dy),fill)
            draw.rectangle((cx-w*.64,cy-h,cx,cy-h*.4),'#fff3ad')
    return im.convert('RGB')


def build():
    dest = ASSETS/'sky'
    dest.mkdir(exist_ok=True)
    sheet = Image.new('RGB',(1600,800))
    for i,(name,angle,layers,colors) in enumerate([
        ('fissure', 90-.32*180/pi, [('fissure', inferno), ('blade', blade)], '100c17 241923 433039 75504a b23717 ff6614 ffd065 fff4ac'),
        ('treasury', 28.81, [('treasury',devourer)], '180f20 332034 623432 99532a c78638 ffcc65 fff5bb cb2942 090612 ff7928')]):
        palette = [bytes.fromhex(c) for c in colors.split()]
        mesh = []
        for key,model in layers:
            layer = list(faces(model(),palette))
            with (dest/(key+'_sky.mesh')).open('wb') as out:
                for corners,color in layer:
                    out.write(pack('>12h3B',*(v for corner in corners for v in corner),*color))
            mesh.extend(layer)
        image = preview(name,angle,mesh)
        if name == "treasury": save_png(image,PREVIEWS/"treasury_idol.png")
        sheet.paste(image.resize((800,800)),(i*800,0))
    save_png(sheet,PREVIEWS/'sky_masonry.png')


class Stone(dict):
    def box(self,x,y,z,w,h,d,mat):
        for a in range(x-w,x+w+1):
            for b in range(y-h,y+h+1):
                for c in range(z-d,z+d+1):
                    self[a,b,c] = mat

    def gem(self,x,y,z,width,height,fire):
        for a in range(-width,width+1):
            for b in range(-height,height+1):
                r = abs(a)/width + abs(b)/height
                if r>1: continue
                color = 1 if r>.88 else 5 if r>.71 else 2 if r>.55 else fire
                if a<=0 and b>=0 and r<.42: color = 6
                for k in range(int(5*(1-r))+2): self[x+a,y+b,z-k] = color


def devourer():
    m = Stone()
    # A monumental coin stamped with radial mint marks behind the idol.
    for x in range(-91,92):
        for y in range(-52,109):
            r = hypot(x,y-23)
            tick = abs((atan2(x,y-23)*48/tau+.5)%1-.5)
            if 63<r<78:
                color = 5 if int(r) in (64,75) else 4 if tick<.15 else 2 if 67<r<73 else 3
                m.box(x,y,130,0,0,3,color)
            if tick<.09 and 78<r<87 and y>23: m.box(x,y,130,0,0,1,4)
    for s in (-1,1):
        # Heavy links disappear past the edges of the sky.
        for j in range(12):
            cx,cy = s*(45+j*12),47+round(j*4+j*j*.68)
            for u in range(-8,9):
                for v in range(-5,6):
                    if 3 < max(abs(u)*.64,abs(v)) <= 5 and abs(u)+abs(v)<12:
                        m.box(cx+s*u,cy+v+round(u*(.33+.11*j)),114,0,0,1,5 if v==5 else 4 if v>0 else 2)
    # Angular funerary mask; recess the sockets and a cavernous smile.
    for x in range(-48,49):
        a = abs(x)
        top = 76-a//2
        bottom = -40+round(a*.45)+max(0,a-30)*2
        for y in range(bottom,top):
            z = 94+a//3+max(0,abs(y-20)-35)//3
            mat = 1 if a>39 else 2 if a>31 else 1
            if y>46-a//3: mat = 3 if (a+y//4)%9<3 else 2
            if top-y in (1,3,4) or a in (39,43,47): mat = 4
            if y<15 and a>26 and (a+y//3)%6<2: mat = 3
            m.box(x,y,z+5,0,0,5,mat)
            if a<=35:
                lip = 1+round(a*a/95)
                jaw = -32+round(a*a/29)
                if jaw<=y<=lip: m.box(x,y,91,0,0,2,8)
                if y in (lip+1,lip+2,jaw-1,jaw-2): m.box(x,y,90,0,0,2,4)
                tooth = (x+3)%7-3
                fang = 14 if 18<a<25 else 8
                if abs(tooth)<3 and (0<=lip-y<fang-abs(tooth)*3 or 0<=y-jaw<7-abs(tooth)*2):
                    m.box(x,y,87,0,0,2,5 if tooth<0 else 4 if tooth<2 else 3)
            # A single blazing slit set deep under the V of the brow.
            lid = round(14*(1-(a/35)**1.5))
            dy = y-29-a//7
            if abs(dy)<=lid+4:
                m.box(x,y,89,0,0,3,8 if abs(dy)<lid+3 else 4)
                if abs(dy)<lid:
                    color = 7 if abs(dy)>lid-4 else 9
                    r = hypot(x,y-29)
                    if r<13: color = 3 if r>11 else 6 if r>9 else 5
                    if a*2+abs(y-29)*.76<9: color = 8
                    if 3<=x<=5 and 32<=y<=35: color = 6
                    m.box(x,y,85,0,0,2,color)
            if 0<=y-43-a//3<6 and a<42:
                m.box(x,y,86+a//5,0,0,4,5 if y-43-a//3==0 else 3)
    m.gem(0,58,87,9,15,7)
    for s in (-1,1):
        # Layered cheek plates, earrings and swept gilt tusks.
        for i in range(34):
            x,y = 13+i,6+round(i*.58)
            m.box(s*x,y,91+i//4,1,2,3,3)
            m.box(s*x,y+2,87+i//4,1,0,1,5)
            if i%6==0: m.box(s*x,y-2,88+i//4,1,1,1,4)
        for i in range(36):
            x,y = 35+round(18*sin(i/21)),40+i
            w = (36-i)//6
            m.box(s*x,y,104,w,1,4,3)
            m.box(s*(x-w),y,99,0,1,1,5)
        m.gem(44*s,13,96,5,11,7)
        hand(m,s)
    return m


def hand(m,s):
    # Foreground gauntlet: cupped palm, four jointed fingers and an opposing thumb.
    for y in range(-72,-19):
        w = min(16,6+(y+72)//2,(-y-8)//2)
        cx = 41+round((y+45)*.21)
        for i in range(-w,w+1):
            z = 76+abs(i)//3
            mat = 3 if i%7==0 else 2 if i%7<4 else 1
            if -59<y<-49: mat = 5 if y in (-58,-51) else 3 if i%4 else 4
            m.box(s*(cx+i),y,z,0,0,5,mat)
    m.gem(s*37,-54,71,6,9,7)
    for finger in range(4):
        x = 35+finger*7
        height = [29,38,42,33][finger]
        for k in range(height):
            t = k/height
            a = round(x+(finger-1)*t*4-8*max(0,t-.64)**2*8)
            y = -33+k+round(3*sin(pi*t))
            z = 73+finger*3-round(8*t)
            w = 3 if t<.65 else 2 if t<.88 else 1
            band = k in range(12,17)
            if band: w+=1
            m.box(s*a,y,z,w,1,w,4 if band else 2 if k%9 else 1)
            m.box(s*(a-w),y,z-w,0,1,0,5 if band or t>.8 else 3)
            if t>.8: m.box(s*a,y,z-w,1,1,0,5 if t>.96 else 4)
        m.gem(s*(x+round((finger-1)*14/height*4)),-16,68+finger*3,3,4,7)
    for k in range(25):
        x,y = 37-round(17*sin(k/17)), -43+k
        w = 4 if k<17 else 3 if k<22 else 2
        m.box(s*x,y,66,w,1,4,3 if k>19 else 2)
        m.box(s*(x-w),y,62,0,1,0,5 if k>17 else 4)
        if 9<=k<13: m.box(s*x,y,66,5,0,5,5 if k==12 else 4)


def inferno():
    m = Stone()
    # Fractured basalt battlements. Each sector sits at a different depth.
    for x in range(-89,90):
        for y in range(-89,90):
            r = hypot(x,y)
            a = atan2(x,y)*14/tau
            bay = round(a)
            u = a-bay
            z = 106+round(7*cos(bay*3))
            h = r-61-round(4*sin(bay*4)+u*7)
            if abs(u)<.43 and 0<h<12-abs(u)*10:
                m.box(x,y,z,0,0,6,4 if h<2 else 1 if h<7 else 0)
                if 3<h<4: m.box(x,y,z-7,0,0,1,3)
            if abs(u)*30<6-abs(h-6)*.27 and -9<h<26:
                m.box(x,y,z-5,0,0,10,2 if u>0 else 0)
                if abs(u)<.033 and h<13: m.box(x,y,z-16,0,0,1,5 if h<6 else 4)
            if abs(u)<.08 and 28<h<32: m.box(x,y,z-6,0,0,2,4)
    return m


def blade():
    m = Stone()
    # A tip-down greatsword with a split fuller and a pair of swept horns.
    for y in range(-79,24):
        w = min(10,(y+79)//3,7+(23-y)//9)
        for x in range(-w,w+1):
            edge = w-abs(x)
            mat = 5 if edge==0 else 4 if edge==1 else 2 if x<0 else 1
            if edge>1 and abs(x)>2:
                if abs(x)==w-2: mat = 3 if x<0 else 2
                elif (y-abs(x))%16==0: mat = 3
            if abs(x)<3: mat = 0
            if abs(x)<2 and y>-70: mat = 6 if y%17<4 else 5
            m.box(x,y,98,0,0,2+min(4,edge),mat)
    for y in range(22,81):
        w = 3 if y<66 else max(0,7-abs(y-70)//2)
        m.box(0,y,99,w,0,w,3 if y%5==0 else 1)
        m.box(0,y,98-w,0,0,1,4)
    for s in (-1,1):
        for t in range(65):
            x = round(49*sin(t*pi/132))
            y = round(21-14*sin(t*pi/66)+38*(t/64)**3)
            z = 95-t//5
            w = max(0,9-t//7)
            m.box(s*x,y,z,w,w,w,1)
            m.box(s*x,y+w,z,1,1,w,3 if t<48 else 5)
            m.box(s*x,y-w,z,1,1,w,4)
            if t in (18,30,41):
                for k in range(14): m.box(s*(x+k//3),y-w-k,z,max(0,3-k//4),0,2,2 if k<10 else 4)
        for t in range(65):
            x = round(49*sin(t*pi/132))
            y = round(21-14*sin(t*pi/66)+38*(t/64)**3)
            z = 95-t//5-max(0,9-t//7)
            m.box(s*x,y,z-2,1,1,2,5 if t<34 else 4)
            if t in (21,38,49): m.gem(s*x,y,z-4,3,5,5)
    for y in (-12,-29,-46): m.gem(0,y,90,4,7,5)
    m.gem(0,19,83,15,20,5)
    m.gem(0,69,90,5,9,5)
    return m


if __name__ == '__main__':
    build()
