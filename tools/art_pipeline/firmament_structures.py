"""Single-piece firmament jigsaws. Coordinates are relative to the foundation centre."""
from itertools import product
from math import atan2, cos, hypot

import nbtlib as nb
from PIL import Image, ImageColor, ImageDraw, ImageFont

from .common import PREVIEWS, read_json, save_png, write_json
from .structure_builder import AIR, CHEST, DATA, DECK, Island, validate as read_template

TOWER, COURT = "broken_crown_tower", "unclaimed_court"
STONE, BRICKS, PILLAR, FRAME, ALTAR = ("sincrown:" + name for name in
    ("firmament_marble", "cracked_gilded_marble", "firmament_pillar", "firmament_portal_frame", "firmament_summon_altar"))
STEP, VINE, SILK, LIGHT = ("minecraft:" + name for name in
    ("quartz_stairs", "quartz_pillar", "chain", "pearlescent_froglight"))
DIRS = {"north": (0,-1), "east": (1,0), "south": (0,1), "west": (-1,0)}
PIERS = ((11,0),(5,9),(-5,9),(-11,0),(-5,-9),(5,-9))
INK = {STONE:"#EDF4FA", BRICKS:"#B09762", PILLAR:"#F8FCFF", FRAME:"#241831",
       STEP:"#C6D7E2", VINE:"#CCC6EF", SILK:"#80709C", LIGHT:"#FFF6DF", CHEST:"#FFAD31", ALTAR:"#C6D7E2"}


def square(r):
    return product(range(-r, r+1), repeat=2)


def step(s, x, y, z, face):
    s.put(x,y,z,STEP, facing=face, half="bottom", shape="straight", waterlogged="false")
    s.put(x,y-1,z,VINE, axis="z" if face in ("north","south") else "x")


def mosaic(x, z, r):
    """Six rays around the central throne, inset in solid marble."""
    d = hypot(x,z)
    a,b = sorted((abs(x),abs(z)))
    petal = (3.5 + 3.0 * cos(3*atan2(z,x))**2) * (r-3)/6.5
    if a == 0 and b in (2,r-2) or a == b == 2: return LIGHT
    if round(d) in (2,r) or abs(d-petal)<.48: return FRAME
    if round(d)==r-1 or (d<petal and (a==0 or a==b)): return BRICKS
    return STONE


def foundation(s):
    # Rigid single_pool_element has a ground-level delta of 1: template y=0
    # replaces terrain y=111. Each of the four approaches rises four full blocks.
    for x,z in square(s.r):
        a,b = sorted((abs(x), abs(z)))
        d = hypot(x,z)
        if d > s.r+.45: continue
        entry = a<=2 and b>s.r-DECK
        top = s.r-b+1 if entry else min(DECK, s.r+1-round(d))
        for y in range(top+1):
            material = FRAME if y==0 else BRICKS if y==2 else STONE
            if y == DECK: material = mosaic(x,z,s.r-DECK-1)
            s.put(x,y,z,material)
        for y in range(top+1, DECK+4):
            s.put(x,y,z,AIR)
        if entry:
            face = ("west" if x>0 else "east") if abs(x)==b else ("north" if z>0 else "south")
            step(s,x,top,z,face)


def helix(s):
    # Four runs of 6 x 3 stairs around an open shaft; wide landings at every
    # corner. The last stairwell cutout ends on the west of the upper gallery.
    for y,x0,z0 in ((10,-6,-5),(16,3,-5),(22,3,4)):
        for x,z in product(range(x0,x0+3), range(z0,z0+3)):
            s.put(x,y,z,BRICKS)
            s.put(x,y-1,z,VINE,axis="y")
        s.put(x0+1,y-1,z0+1,LIGHT)
    for i,lane in product(range(6), range(3)):
        step(s,-6+lane,5+i,3-i,"north")
        step(s,i-3,11+i,-5+lane,"east")
        step(s,3+lane,17+i,i-2,"south")
        step(s,2-i,23+i,4+lane,"west")
    for y in range(5,28):
        s.put(0,y,0,PILLAR,axis="y")
        dx,dz = tuple(DIRS.values())[y//2%4]
        s.put(dx,y,dz,LIGHT if y%4==0 else BRICKS)


def broken_crown_tower():
    s = Island(TOWER,15)
    foundation(s)
    for x,z in square(10):
        d = hypot(x,z)
        a,b = sorted((abs(x),abs(z)))
        if d<=9.6 and not (-3<=x<=0 and 4<=z<=6): s.put(x,28,z,mosaic(x,z,9))
        if 8.5<=d<9.7:
            for y in (14,23,27,29): s.put(x,y,z,BRICKS if y!=23 else FRAME)
            if a==0:
                for y in range(16,23): s.put(x,y,z,SILK,axis="y",waterlogged="false")
                s.put(x,15,z,LIGHT)
            for y in range(30,30+max(0,9-abs(a-4)*3)):
                s.put(x,y,z,FRAME if y==30 else BRICKS if y%2 else STONE)
            if a<=4:
                for h in (14,23):
                    for j in range(1,(0,1,2,4,6)[a]+1):
                        s.put(x,h-j,z,BRICKS if j==(0,1,2,4,6)[a] else STONE)
        if (a,b) in ((4,8),(6,7)):
            for y in range(5,30):
                if y%9==0: s.put(x,y,z,BRICKS)
                else: s.put(x,y,z,PILLAR,axis="y")
    helix(s)
    s.put(0,29,0,CHEST,facing="south",type="single",waterlogged="false")
    return s


def unclaimed_court():
    s = Island(COURT,21)
    foundation(s)
    s.put(0,5,0,ALTAR)
    # Keep the full collision envelope; fractures are in the marble, not LOS holes.
    for cx,cz in PIERS:
        for u,v in square(1):
            for y in range(5,15):
                if y==5 or y>=11 and (y+u-v+cx)%4==0: s.put(cx+u,y,cz+v,BRICKS)
                elif y==13 or (u*v!=0 and y<13): s.put(cx+u,y,cz+v,STONE)
                else: s.put(cx+u,y,cz+v,PILLAR,axis="y")
    for x,z in square(19):
        if min(abs(x),abs(z))>3 and round(hypot(x,z))==18:
            s.put(x,4,z,FRAME)
            s.put(x,5,z,LIGHT if (x+z)%5==0 else BRICKS)
    return s


def resources(name):
    key = "sincrown:"+name
    tower = name == TOWER
    # Rotation pivots about a corner, not the centre. Starts ≥5 chunks apart
    # cannot overlap even when the two templates extend towards one another.
    placement = {"type":"minecraft:random_spread", "spacing":8 if tower else 15,
                 "separation":6 if tower else 10, "salt":8024311 if tower else 8711327}
    if tower:
        placement["exclusion_zone"] = {"other_set":"sincrown:"+COURT, "chunk_count":4}
        def item(id_):
            return {"type":"minecraft:item", "name":id_}
        yield f"loot_table/chests/{name}.json", {"type":"minecraft:chest", "pools":[
            {"rolls":1, "entries":[item("sincrown:sovereign_seal")]},
            {"rolls":4, "entries":[item("minecraft:"+i) for i in
                ("amethyst_shard","string","iron_ingot","gold_ingot","bread")]}]}
    yield f"worldgen/structure_set/{name}.json", {
        "structures":[{"structure":key, "weight":1}], "placement":placement}
    yield f"worldgen/template_pool/{name}.json", {
        "name":key, "fallback":"minecraft:empty", "elements":[{"weight":1, "element":{
            "element_type":"minecraft:single_pool_element", "location":key,
            "processors":{"processors":[]}, "projection":"rigid"}}]}
    yield f"worldgen/structure/{name}.json", {
        "type":"minecraft:jigsaw", "biomes":"sincrown:inverted_firmament", "step":"surface_structures",
        "spawn_overrides":{}, "terrain_adaptation":"none", "start_pool":key, "size":1,
        "start_height":{"absolute":112}, "max_distance_from_center":48, "use_expansion_hack":False}


def validate(path=None, registered=None):
    """Check the actual saved palette, path geometry, loot and jigsaw links."""
    if path is None:
        return {n:validate(DATA/"structure"/(n+".nbt"), registered) for n in (TOWER, COURT)}
    cells = read_template(path, registered)
    tag = nb.load(path)
    def check(ok, reason):
        if not ok: raise ValueError(f"{path.name}: {reason}")
    check(path.stem in (TOWER, COURT), "unexpected firmament template")
    tower = path.stem==TOWER
    r = 15 if tower else 21
    ty = 29 if tower else 5
    check(tuple(tag["size"])==(2*r+1,39 if tower else 15,2*r+1) and not tag["entities"], "dimensions/entities")
    for relative, spec in resources(path.stem):
        check(read_json(path.parents[1]/relative)==spec, f"placement or loot mismatch: {relative}")
    stairs = {}
    for b in tag["blocks"]:
        state = tag["palette"][b["state"]]
        material = state["Name"]
        check(material in INK or material==AIR, f"unexpected material {material}")
        if material==STEP:
            x,y,z = map(int,b["pos"])
            props = state["Properties"]
            face = str(props["facing"])
            check(face in DIRS and props==dict(facing=face, half="bottom", shape="straight",
                                          waterlogged="false"), "invalid stair")
            stairs[x-r,y,z-r] = face
        if material==CHEST:
            check(b.get("nbt")=={"id":CHEST,"LootTable":"sincrown:chests/"+TOWER} and
                  state["Properties"]==dict(facing="south", type="single", waterlogged="false"), "invalid chest")
        else: check("nbt" not in b, "unexpected block entity")
    check(list(cells.values()).count(CHEST)==int(tower) and
          list(cells.values()).count(ALTAR)==int(not tower), "wrong number of chests/altars")
    def clear(x,y,z,h):
        return all((x,y+i,z) not in cells for i in range(1,h+1))
    check(cells.get((0,ty,0))==(CHEST if tower else ALTAR) and clear(0,ty,0,4)
          and cells.get((0,ty-1,0)) in (STONE, BRICKS, FRAME), "missing or blocked focus")
    # Work backwards from in front of the chest or altar. Only descend steps
    # from their high side; never assume a one-block jump or diagonal squeeze.
    floors = {p for p,material in cells.items() if material in (STONE,BRICKS,FRAME,LIGHT,STEP)
              and p[1]<=ty-1 and clear(*p,3)}
    todo = [(0,ty-1,1)]
    reached = set()
    while todo:
        p = todo.pop()
        if p not in floors or p in reached: continue
        reached.add(p)
        for face,(dx,dz) in DIRS.items():
            if p in stairs and stairs[p]!=face: continue
            q = p[0]-dx,p[1]-int(p in stairs),p[2]-dz
            if stairs.get(q, face)==face: todo.append(q)
    for face,(dx,dz) in DIRS.items():
        for lane,k in product(range(-2,3), range(6)):
            x,z = (k-r)*dx+lane*dz, (k-r)*dz+lane*dx
            p = x,min(k+1,DECK),z
            check(p in reached and clear(*p,5) and stairs.get(p)==(face if k<4 else None), f"entry {p}")
    check(len(stairs)==(152 if tower else 80) and stairs.keys()<=reached, "missing or unreachable stairs")
    if tower:
        for y in range(5,29):
            row = [p for p in stairs if p[1]==y]
            check(len(row)==3, f"flight width at {y}")
            for x,h,z in row:
                dx,dz = DIRS[stairs[x,h,z]]
                check((x-dx,h-1,z-dz) in reached, f"broken flight at {(x,h,z)}")
        for y,x0,z0 in ((4,-6,4),(10,-6,-5),(16,3,-5),(22,3,4),(28,-6,4)):
            check(all((x0+i,y,z0+j) in reached for i,j in product(range(3),repeat=2)), f"landing {y}")
        check(all((x,28,z) in reached for x,z in square(3) if x or z), "upper walk")
    else:
        cover = {(x+i,z+j) for x,z in PIERS for i,j in square(1)}
        for x,z in square(16):
            if (x,z) in cover:
                check(all(cells.get((x,y,z)) in (PILLAR,BRICKS,STONE) for y in range(5,15)), f"thin cover {(x,z)}")
            elif (x or z) and hypot(x,z)<=16:
                check((x,4,z) in reached and clear(x,4,z,10), f"arena obstruction {(x,z)}")
        check(all((x,4,z) in reached for x,z in square(16) if 13<=hypot(x,z)<=16), "outer circuit")
    return cells


def preview(name, cells):
    """Isometric silhouette and floor cuts rendered from the saved template."""
    tower = name==TOWER
    board = Image.new("RGB",(1200,860),"#120A14")
    draw = ImageDraw.Draw(board)
    font = ImageFont.load_default(17)
    def title(x,y,text):
        draw.text((x,y),text,INK[PILLAR],font,anchor="ma")
    title(300,20,name.upper().replace("_","  ")+"    /    SOUTH EAST")
    # Oblique view from between an entrance and a pier to keep the centre in sight.
    scale = 11 if tower else 10
    ax,az = scale, 5 if tower else 4
    yy = 658 if tower else 555
    for (x,y,z),block in sorted(cells.items(),key=lambda kv:sum(kv[0])):
        side = 3 if tower else 2
        u,v = 300+x*ax-z*az, yy+x*side+z*6-y*scale
        top = [(u,v),(u+ax,v+side),(u+ax-az,v+side+6),(u-az,v+6)]
        for i,delta,shade in ((1,(1,0,0),(.52,.58,.64)),(2,(0,0,1),(.78,.82,.86)),(0,(0,1,0),(1,1,1))):
            if (x+delta[0],y+delta[1],z+delta[2]) in cells: continue
            edge = top[i:i+2]
            face = edge+[(a,b+scale) for a,b in reversed(edge)] if i else top
            color = tuple(int(a*b) for a,b in zip(ImageColor.getrgb(INK[block]),shade))
            if block==SILK:
                draw.line((u+3,v+4,u+3,v+scale+4),INK[SILK],2)
            else: draw.polygon(face,color)
    cuts = ((0,4),(5,27),(28,29),(30,38)) if tower else ((0,4),(5,5),(6,12),(13,14))
    for i,(lo,hi) in enumerate(cuts):
        cx,cy = 740+(i%2)*305, 222+(i//2)*415
        title(cx,cy-178,f"NORTH UP    /    Y {lo:02} - {hi:02}")
        unit = 9 if tower else 7
        for (x,y,z),b in sorted(cells.items(),key=lambda kv:(kv[1]==STEP,kv[0][1])):
            if not lo<=y<=hi: continue
            u,v = cx+x*unit-unit//2, cy+z*unit-unit//2
            draw.rectangle((u,v,u+unit-2,v+unit-2),INK[b])
    title(300,818,"SILVER   /   QUARTZ STAIRS        GOLD   /   CHEST" if tower else
          "IVORY   /   SIX PIERS        SILVER   /   ALTAR")
    save_png(board, PREVIEWS/f"firmament_structure_{name}.png")


def build():
    for make in (broken_crown_tower, unclaimed_court):
        s = make()
        for path,data in resources(s.name):
            write_json(DATA/path, data)
        s.write_template()
        preview(s.name,validate(DATA/"structure"/(s.name+".nbt")))


if __name__ == "__main__":
    build()
