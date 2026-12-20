"""1.21.1 rigid jigsaw starts, authored in blocks relative to each island centre."""
import gzip
import io
import math
import re
from itertools import product

import nbtlib as nb

from .common import ASSETS, PREVIEWS, write_json
from .preview_renderer import floor_plans

DATA = ASSETS.parents[1] / "data/sincrown"
STONE, BRICK, COLUMN, CRYSTAL, ALTAR = ("sincrown:"+n for n in (
    "mirror_stone", "mirror_stone_bricks", "mirror_pillar", "fractured_emerald_crystal", "mirror_summon_altar"))
BLACK, WALL, STAIR, CHEST = ("minecraft:"+n for n in (
    "obsidian", "polished_blackstone_brick_wall", "polished_blackstone_brick_stairs", "chest"))
LOOT = "sincrown:chests/mirror_watchtower"
DECK = 4
AIR = "minecraft:air"
INK = {STONE: "#304650", BRICK: "#62808b", COLUMN: "#aecdd1", CRYSTAL: "#2ad69f",
       ALTAR: "#dc98ff", BLACK: "#30264a", WALL: "#947a99", STAIR: "#edba65", CHEST: "#ffed94"}


def spiral():
    """A square helix, with level corner landings rather than diagonal jumps."""
    x, z, y = 1, 2, DECK
    for _ in range(2):
        for dx, dz, face in ((-1,0,"west"), (0,-1,"north"), (1,0,"east"), (0,1,"south")):
            for _ in range(3):
                y += 1
                yield x,y,z,face
                x, z = x+dx, z+dz
            yield x,y,z,None
            x, z = x-dz, z+dx


class Island:
    def __init__(self, name, radius):
        self.name, self.r, self.blocks = name, radius, {}

    def put(self, x, y, z, block, **props):
        assert max(abs(x),abs(z)) <= self.r and y>=0
        self.blocks[x,y,z] = (block,tuple(sorted(props.items())))

    def plinth(self, radius):
        for x,z in product(range(-radius,radius+1),repeat=2):
            d = math.hypot(x,z)
            if d > radius+.42:
                continue
            for y in range(DECK):
                if d < radius-1.2*(DECK-y)+.4*math.sin(2*x+z):
                    self.put(x,y,z,BLACK if y==3 or (x+2*z)%7==0 else STONE)
            # Concentric obsidian inlay, silver compass spokes and mirrored facets.
            ring = int(d+.4) in (3,10,radius)
            spoke = min(abs(x),abs(z))==0 or abs(x)==abs(z)
            mat = BLACK if ring else BRICK if spoke or int(d+.4)==radius-1 else STONE
            self.put(x,DECK,z,mat)

    def export(self, layers):
        # Clear overhanging shards inside the building volume when worldgen places
        # the rigid template. Omit air elsewhere to preserve the surrounding terrain.
        for (x,deck,z) in list(self.blocks):
            if deck!=DECK: continue
            for y in range(5,26):
                self.blocks.setdefault((x,y,z),(AIR,()))
        palette, entries = {}, []
        def ints(seq):
            return nb.List[nb.Int](map(nb.Int,seq))
        for (x,y,z),state in sorted(self.blocks.items(),key=lambda kv:kv[0][1]):
            index = palette.setdefault(state,len(palette))
            entry = nb.Compound(pos=ints((x+self.r,y,z+self.r)),state=nb.Int(index))
            if state[0]==CHEST:
                entry["nbt"]=nb.Compound(id=nb.String(CHEST), LootTable=nb.String(LOOT))
            entries.append(entry)
        states=[]
        for name, props in palette:
            state=nb.Compound(Name=nb.String(name))
            if props:
                state["Properties"]=nb.Compound({k:nb.String(v) for k,v in props})
            states.append(state)
        width = 2*self.r+1
        tag = nb.File({"DataVersion":nb.Int(3955), "size":ints((width,1+max(p[1] for p in self.blocks),width)),
                       "palette":nb.List[nb.Compound](states), "blocks":nb.List[nb.Compound](entries),
                       "entities":nb.List[nb.Compound]()})
        dest=DATA/"structure"/(self.name+".nbt")
        dest.parent.mkdir(exist_ok=True,parents=True)
        buf=io.BytesIO()
        tag.write(buf)
        dest.write_bytes(gzip.compress(buf.getvalue(),mtime=0))
        cells=validate(dest)
        floor_plans(cells,self.r,layers,INK,PREVIEWS/(self.name+".png"))
        self.worldgen()

    def worldgen(self):
        root=DATA/"worldgen"
        n="sincrown:"+self.name
        write_json(root/"template_pool"/(self.name+".json"),{
            "name":n,"fallback":"minecraft:empty","elements":[{"weight":1,"element":{
            "element_type":"minecraft:single_pool_element","location":n,"processors":{"processors":[]},
            "projection":"rigid"}}]})
        write_json(root/"structure"/(self.name+".json"),{"type":"minecraft:jigsaw",
            "biomes":"sincrown:mirror_rift","step":"surface_structures","spawn_overrides":{},
            "terrain_adaptation":"none","start_pool":n,"size":1,"start_height":{"absolute":64},
            "max_distance_from_center":48,"use_expansion_hack":False})
        tower=self.name=="mirror_watchtower"
        placement={"type":"minecraft:random_spread","spacing":7 if tower else 13,"separation":4 if tower else 8,
                   "salt":6245117 if tower else 882751}
        if tower:
            placement["exclusion_zone"]={"other_set":"sincrown:mirror_sanctum","chunk_count":3}
        write_json(root/"structure_set"/(self.name+".json"),{
            "structures":[{"structure":n,"weight":1}],"placement":placement})


def tower():
    tower=Island("mirror_watchtower",9)
    tower.plinth(8)
    put=tower.put
    for y in range(5,29):
        for x,z in product(range(-6,7),repeat=2):
            dist=math.hypot(x,z)
            if dist<5.8 and y in (10,16,22,28) and max(abs(x),abs(z))>2:
                put(x,y,z,BRICK if dist<4 else STONE)
            if not 5.45<=dist<6.48:
                continue
            # Four doors on ground level and lancets in each bay.
            edge=min(abs(x),abs(z))
            rise=(y-5)%6
            if edge<=1 and (rise<3 or (rise==3 and edge==0)):
                if y>5 and rise==0:
                    put(x,y,z,WALL)
                continue
            if edge==3 and 1<=rise<=3:
                continue
            put(x,y,z,COLUMN if edge==2 else BLACK if rise==5 else BRICK)
        put(0,y,0,COLUMN)
        if y in (7,13,19,25):
            for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
                put(dx,y,dz,CRYSTAL)
    for x,y,z,face in spiral():
        if face:
            put(x,y,z,STAIR,facing=face,half="bottom",shape="straight",waterlogged="false")
            put(x,y-1,z,BLACK)
        else:
            put(x,y,z,BRICK)
    stairwell={(x,z) for x,y,z,_ in spiral() if y>=25}
    for x,z in product(range(-6,7),repeat=2):
        if max(abs(x),abs(z))<=2 and (x,z) not in stairwell:
            put(x,28,z,BRICK)
        if 5.4<math.hypot(x,z)<6.48 and (x+z)%3:
            put(x,29,z,WALL)
    put(0,29,0,CHEST,facing="west",type="single",waterlogged="false")
    for i,(dx,dz) in enumerate(((1,0),(0,1),(-1,0),(0,-1))):
        for side in (-1,1):
            x,z=dx*6+dz*side*2,dz*6+dx*side*2
            for y in range(4,31):
                put(x,y,z,BLACK if y%6==4 else COLUMN)
            for y in (10,16,22,28):
                put(x+dx,y,z+dz,BRICK)
                put(x+dx,y+1,z+dz,CRYSTAL)
        # A broken spire silhouetted over each cardinal buttress.
        h=(10,6,13,8)[i]
        for y in range(h):
            for u in range(-2,3):
                if abs(u)>max(0,2-y//3): continue
                put(dx*5+dz*u,29+y,dz*5+dx*u,COLUMN if u==0 else BLACK)
        put(dx*5,29+h,dz*5,CRYSTAL)
        for y in (12+i,21+i):
            for k in range(3):
                put(9*dx,y+k,9*dz,CRYSTAL if k!=1 else BLACK)
            put(8*dx+dz,y+1,8*dz+dx,CRYSTAL)
    tower.export([(4,4),(5,10),(11,16),(17,22),(23,28),(29,42)])


def sanctum():
    s=Island("mirror_sanctum",17)
    s.plinth(17)
    put=s.put
    put(0,5,0,ALTAR)
    for sx,sz in product((-1,1),repeat=2):
        for u,v in product(range(-2,3),repeat=2):
            x,z=sx*(6+u),sz*(6+v)
            put(x,5,z,BLACK)
            if max(abs(u),abs(v))<2:
                h=13-((u+2*v)%4)
                for y in range(6,h+1):
                    put(x,y,z,COLUMN if y!=9 else BRICK)
                if (u,v) in ((1,1),(-1,0)): put(x,h+1,z,CRYSTAL)
            elif u*v==0:
                put(x,6,z,BRICK)
        # Pairs of crumbling diagonal outer piers, with stone ribs and a missing keystone.
        for k in range(-3,4):
            x,z=sx*(11+k),sz*(11-k)
            if abs(k)==3:
                for y in range(5,14):
                    put(x,y,z,COLUMN)
                    put(x-sx,y,z,BRICK if y%4==0 else BLACK)
                put(x,14,z,CRYSTAL)
            elif k or sx!=sz:
                for y in (12-abs(k),13-abs(k)):
                    put(x,y,z,BRICK)
                    put(x+sx,y,z,BLACK)
    for i,(dx,dz) in enumerate(((0,1),(1,0),(0,-1),(-1,0))):
        for t in (-1,1):
            x,z=15*dx+t*4*dz,15*dz+t*4*dx
            for y in range(5,15+(i+t)%4):
                for u,v in ((0,0),(dx,dz),(t*dz,t*dx)):
                    put(x+u,y,z+v,BLACK if y in (5,10,14) else COLUMN)
            put(x,15+(i+t)%4,z,CRYSTAL)
            for a in range(1,5):
                if (i+t)%4==1 and a>=3: break
                for h in (0,1):
                    put(x-a*t*dz,10+a+h,z-a*t*dx,BRICK if h else BLACK)
        for t in (-1,1):
            put(14*dx+t*4*dz,5,14*dz+t*4*dx,CRYSTAL)
    s.export([(0,3),(4,4),(5,5),(6,9),(10,13),(14,19)])


def validate(path, registered=None):
    """Reject malformed templates before checking the traversable rooms."""
    def check(ok,why):
        if not ok: raise ValueError(f"{path.name}: {why}")
    raw=gzip.decompress(path.read_bytes())
    buf=io.BytesIO(raw)
    tag=nb.File.parse(buf)
    check(buf.tell()==len(raw) and raw.endswith(b"\0"),"trailing or incomplete NBT")
    # nbtlib tolerates some short reads. Require an exact binary round-trip.
    out=io.BytesIO()
    tag.write(out)
    check(out.getvalue()==raw,"noncanonical or truncated NBT")
    def triple(seq):
        return isinstance(seq,nb.List[nb.Int]) and len(seq)==3
    check(isinstance(tag["DataVersion"],nb.Int) and int(tag["DataVersion"])==3955
          and triple(tag["size"]) and min(tag["size"])>0,"bad template header")
    size=tuple(map(int,tag["size"]))
    r=size[0]//2
    cells,seen={},set()
    for field in ("blocks","palette","entities"):
        check(isinstance(tag[field],nb.List[nb.Compound]),f"invalid {field} list")
    check(tag["blocks"] and tag["palette"],"missing template data")
    for state in tag["palette"]:
        name=state["Name"]
        check(isinstance(name,nb.String) and re.fullmatch(r"[a-z0-9_.-]+:[a-z0-9_./-]+",name),"invalid block ID")
        if registered is not None and name.startswith("sincrown:"):
            check(name in registered, f"unknown block {name}")
        if "Properties" in state:
            props=state["Properties"]
            check(isinstance(props,nb.Compound) and all(isinstance(v,nb.String) for v in props.values()),"invalid state")
    for b in tag["blocks"]:
        check(triple(b["pos"]) and isinstance(b["state"],nb.Int)
              and 0<=b["state"]<len(tag["palette"]),"bad position or palette index")
        x,y,z=map(int,b["pos"])
        check(0<=x<size[0] and 0<=y<size[1] and 0<=z<size[2],"bounds")
        state=tag["palette"][int(b["state"])]
        name=str(state["Name"])
        if name==CHEST and path.stem=="mirror_watchtower": check(b["nbt"]["LootTable"]==LOOT,"wrong tower chest")
        check((x,y,z) not in seen,"overlapping blocks")
        seen.add((x,y,z))
        if name!=AIR: cells[x-r,y,z-r]=name
    if path.stem=="mirror_watchtower":
        check(size==(19,43,19),"tower dimensions")
        check(cells.get((0,29,0))==CHEST and (0,30,0) not in cells,"chest blocked")
        previous=(2,4,2)
        for x,y,z,face in spiral():
            check(cells.get((x,y,z))==(STAIR if face else BRICK),f"stair missing {x,y,z}")
            check(all((x,y+i,z) not in cells for i in (1,2,3)),f"low ceiling {x,y,z}")
            px,py,pz=previous
            check(abs(px-x)+abs(pz-z)==1 and y-py==int(face is not None),"broken helix")
            previous=x,y,z
        check(all((1,y,z) not in cells for z in range(3,8) for y in (5,6)),"entrance blocked")
        check(all((x,28,2) in cells and (x,29,2) not in cells for x in range(3)),"top landing")
    elif path.stem=="mirror_sanctum":
        check(size==(35,26,35),"arena dimensions")
        check(cells.get((0,5,0))==ALTAR,"missing summoning focus")
        for x,z in product((-6,6),repeat=2):
            check(all((x+i,y,z+j) in cells for i,j,y in product(range(-1,2),range(-1,2),range(5,11))),"thin cover")
        floor={(x,z) for x,y,z in cells if y==4 and all((x,h,z) not in cells for h in (5,6,7))}
        check(all((0,i) in floor and (i,0) in floor for i in range(-17,18) if i),"blocked approach")
        todo=[(0,1)]
        while todo:
            x,z=todo.pop()
            if (x,z) in floor:
                floor.remove((x,z))
                todo.extend(((x+1,z),(x-1,z),(x,z+1),(x,z-1)))
        check(not floor,"isolated arena floor")
    return cells


def build():
    tower()
    sanctum()
