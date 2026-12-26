"""Square clockworks and suspended bell. All coordinates are relative to island centre."""
from itertools import product
from math import hypot

from PIL import Image, ImageDraw, ImageFont

from .common import PREVIEWS, save_png
from .structure_builder import AIR, CHEST, DECK, STAIR, Island

STONE, BRICK, POST, FRAME, LIGHT, ALTAR = ('sincrown:slumber_' + s for s in
    ('stone', 'bricks', 'pillar', 'frame', 'crystal', 'summon_altar'))
INK = {STONE:'#1A2228', BRICK:'#1E3A5F', POST:'#D6E4F0', FRAME:'#8C9BA5',
       LIGHT:'#6EC6FF', STAIR:'#D6E4F0', CHEST:'#9B7EDE', ALTAR:'#9B7EDE'}
DIRECTIONS = {'north':(0,-1), 'east':(1,0), 'south':(0,1), 'west':(-1,0)}
PIERS = tuple(product((-8,8), repeat=2))


def square(r):
    return product(range(-r, r+1), repeat=2)


def step(s, x, y, z, face):
    s.put(x, y, z, STAIR, facing=face, half='bottom', shape='straight', waterlogged='false')
    if y:
        s.put(x, y-1, z, FRAME)


def dais(s):
    # The lowest half-step rests directly on the island at world Y=63.
    for x,z in square(s.r):
        a,d = sorted((abs(x),abs(z)))
        if d > s.r-5 and a <= 2:
            y = s.r-d
            face = ('west' if x>0 else 'east') if abs(x)==d else ('north' if z>0 else 'south')
            step(s,x,y,z,face)
            top = y-2
        else:
            top = min(DECK, s.r-d) if a==3 else DECK-max(0,d-(s.r-5))*2
        for h in range(top+1):
            block = FRAME if h==0 or h==top else STONE
            if h==DECK:
                block = BRICK if d in (2, s.r-6) or a==2 else STONE
                if d in (s.r-5, 6) or a==d==3: block = FRAME
                if (a,d) in ((0,3),(3,6),(0,s.r-6),(3,s.r-5)): block = LIGHT
            s.put(x,h,z,block)
        for h in range(11):
            s.blocks.setdefault((x,h,z),(AIR,()))


def stopped_clocktower():
    s = Island('stopped_clocktower',14)
    dais(s)
    put = s.put
    # Open shaft, recessed vertical windows; one frozen 02:00 dial on each face.
    for dx,dz in DIRECTIONS.values():
        for u in range(-8,9):
            x,z = dx*8+dz*u, dz*8-dx*u
            a = abs(u)
            for y in range(5,29):
                if y<=10 and a<=2: continue
                if y<=14 and a in (0,4,5) and y not in (5,11,14): continue
                block = POST if a in (3,7) else BRICK
                if y in (11,14,28) or a==8: block = FRAME
                if 15<=y<=27 and a<=6:
                    v = y-21
                    r = round(hypot(u,v))
                    block = FRAME if r==6 else STONE if r<6 else BRICK
                    if (a,abs(v)) in ((0,5),(5,0),(4,2),(2,4)): block = POST
                    if (u==0 and 0<=v<=4) or (u,v) in ((1,1),(2,1),(3,2)): block = LIGHT
                put(x,y,z,block,**({'axis':'y'} if block==POST else {}))
            for y in (14,28): put(x+dx,y,z+dz,FRAME)
            put(x,29,z,LIGHT if a in (0,7) else BRICK)
    for x,z in square(7):
        if not (x in (5,6) and 1<=z<=4):
            put(x,28,z,FRAME if max(abs(x),abs(z))==3 else BRICK)
    # Three two-wide flights around a pendulum. Landing squares extend one
    # block past each change of direction, including the top stairwell exit.
    for y,x0 in ((12,-6),(20,5)):
        for x,z in product(range(x0,x0+3),range(-6,-3)):
            put(x,y,z,BRICK)
    for i,lane in product(range(8),(5,6)):
        step(s,-lane,5+i,4-i,'north')
        step(s,i-3,13+i,-lane,'east')
        step(s,lane,21+i,i-3,'south')
    for y in range(11,28): put(0,y,0,POST,axis='y')
    for x,z in square(1):
        for y in range(8,12):
            if abs(x)+abs(z)+abs(y-10)<=2: put(x,y,z,LIGHT if y==10 else FRAME)
    put(0,29,0,CHEST,facing='south',type='single',waterlogged='false')
    for x,z in product((-7,7),repeat=2):
        for y in range(29,34): put(x,y,z,POST,axis='y')
        put(x,34,z,LIGHT)
    for x,z in square(8):
        if max(abs(x),abs(z)) in (6,7,8): put(x,33,z,FRAME)
    return preview(s, s.write_template(), ((0,4),(5,12),(13,20),(21,29)))


def eternal_belfry():
    s = Island('eternal_belfry',21)
    dais(s)
    put = s.put
    put(0,5,0,ALTAR)
    for cx,cz in PIERS:
        for u,v in square(1):
            for y in range(5,22):
                block = POST if y not in (14,19,21) else FRAME
                if y in (15,20) and not u*v: block = LIGHT
                put(cx+u,y,cz+v,block,**({'axis':'y'} if block==POST else {}))
    # Open square cornice and crossing beams bearing a flared, hollow bell.
    for x,z in square(11):
        a,d = sorted((abs(x),abs(z)))
        if 7<=d<=10:
            put(x,21,z,FRAME if d in (7,10) else BRICK)
            put(x,22,z,LIGHT if d==8 and a in (0,8) else STONE)
        if 6<=d<=11: put(x,23,z,FRAME if d in (6,11) else BRICK)
        if a<=1 and d<7: put(x,22,z,POST,axis='x' if abs(x)>abs(z) else 'z')
        for y,r in ((14,4),(15,4),(16,3),(17,3),(18,3),(19,3),(20,2),(21,1)):
            if d==r or (y in (15,19) and d==r-1) or (y>=20 and d<r):
                block = FRAME if y in (14,19) else BRICK
                if y==15 or (y==18 and a==0): block = LIGHT
                put(x,y,z,block)
    put(0,13,0,LIGHT)
    for y in range(14,20): put(0,y,0,POST,axis='y')
    return preview(s, s.write_template(), ((0,4),(5,12),(13,20),(21,23)))


def check_template(name, size, cells, facing, check):
    tower = name=='stopped_clocktower'
    r = 14 if tower else 21
    check(size==(2*r+1,35 if tower else 24,2*r+1),'bounds')
    target = CHEST if tower else ALTAR
    ty = 29 if tower else 5
    check(cells.get((0,ty,0))==target and list(cells.values()).count(target)==1
          and (0,ty+1,0) not in cells,'blocked or missing centrepiece')
    def clear(x,y,z,h):
        return all((x,y+i,z) not in cells for i in range(1,h+1))
    # Traverse only cardinal neighbours with actual tread orientation; no jumps.
    walk = {p for p,b in cells.items() if b not in (CHEST,ALTAR) and clear(*p,3)}
    def traverse(start):
        todo = [start]
        reached = set()
        while todo:
            p = todo.pop()
            if p in reached or p not in walk: continue
            reached.add(p)
            x,y,z = p
            for face,(dx,dz) in DIRECTIONS.items():
                if p in facing and facing[p]!=face: continue
                q = x+dx,y+1,z+dz
                if facing.get(q)==face: todo.append(q)
                flat = x+dx,y,z+dz
                if flat not in facing: todo.append(flat)
        return reached
    reached = set.intersection(*(traverse((dx*r,0,dz*r)) for dx,dz in DIRECTIONS.values()))
    check((0,ty-1,1) in reached,'unreachable centrepiece')
    for face,(dx,dz) in DIRECTIONS.items():
        for lane in range(-2,3):
            for y in range(5):
                x,z = (y-r)*dx+lane*dz, (y-r)*dz+lane*dx
                check(facing.get((x,y,z))==face and clear(x,y,z,5),'entrance')
            for d in range(r-5,r-8,-1):
                check((-d*dx+lane*dz,4,-d*dz+lane*dx) in reached,'entry landing')
    if tower:
        check(len(facing)==148,'tread count')
        for y in range(5,29):
            flight = [(x,z) for x,h,z in facing if h==y]
            check(len(flight)==2,'flight width')
            for x,z in flight:
                dx,dz = DIRECTIONS[facing[x,y,z]]
                check((x,y,z) in reached and (x-dx,y-1,z-dz) in reached,'broken flight')
        for y,x0,z0 in ((4,-6,5),(12,-6,-6),(20,5,-6),(28,5,5)):
            check(all((x,y,z) in reached for x,z in product(range(x0,x0+2),range(z0,z0+2))), 'turn')
        check(all((x,28,z) in reached for x,z in square(4) if x or z),'top deck')
    else:
        cover = {(x+i,z+j) for x,z in PIERS for i,j in square(1)}
        for x,z in square(16):
            if (x,z) in cover:
                check(all(cells.get((x,y,z))==POST for y in range(5,14)),'thin cover')
            elif x or z:
                check((x,4,z) in reached and clear(x,4,z,8),'arena obstruction')
        check(all((x,4,z) in reached for x,z in square(16) if 5.5<=hypot(x,z)<=9
                  or 13<=max(abs(x),abs(z))<=16),'broken circuit')


def preview(s, cells, cuts):
    """South elevation and north-up horizontal cuts of the actual saved blocks."""
    board = Image.new('RGB',(1080,744),'#0A0D10')
    draw = ImageDraw.Draw(board)
    font = ImageFont.load_default(15)
    draw.text((24,18),s.name.upper()+'   /   SOUTH',INK[LIGHT],font)
    scale = 320//(2*s.r+1)
    for (x,y,z),block in sorted(cells.items(),key=lambda item:item[0][2]):
        u,v = 180+x*scale-scale//2, 548-y*scale
        draw.rectangle((u,v,u+scale-1,v+scale-1), INK[block])
    for i,(lo,hi) in enumerate(cuts):
        cx,cy = 540+360*(i%2), 194+358*(i//2)
        draw.text((cx,cy-182),f'NORTH UP   /   Y {lo:02} - {hi:02}', INK[LIGHT],font,anchor='ma')
        # Overlay treads so the last flight stays legible beneath the roof deck.
        layer = sorted(cells.items(),key=lambda item:(item[1]==STAIR,item[0][1]))
        for (x,h,z),block in layer:
            if not lo<=h<=hi: continue
            u,v = cx+x*scale-scale//2, cy+z*scale-scale//2
            draw.rectangle((u,v,u+scale-2,v+scale-2),INK[block])
            if block==STAIR and scale>=10:
                draw.text((u+scale//2,v+scale//2),str(h),'#0A0D10',ImageFont.load_default(9),anchor='mm')
    draw.text((24,682),'ICE: STAIRS    /    BLUE: LIGHT',INK[STAIR],font)
    draw.text((24,708),'VIOLET: CHEST OR ALTAR',INK[ALTAR],font)
    save_png(board,PREVIEWS/f'slumber_structure_{s.name}.png')
    return cells
