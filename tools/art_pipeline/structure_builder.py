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


FRAME, GOLD, PIER, GEM, SCALE = ("sincrown:"+n for n in (
    "gilded_blackstone_frame", "treasury_bricks", "treasury_pillar", "gilded_crystal_cluster", "treasury_summon_altar"))
TREASURY_INK = {FRAME:"#58400A", GOLD:"#B57522", PIER:"#EDBF38", GEM:"#FFF6B0", SCALE:"#FF6A5A",
                BLACK:"#30202A", WALL:"#9B1D2C", STAIR:"#FFF6B0", CHEST:"#FF6A5A"}
COLUMNS = [(round(8*math.cos(i*math.pi/3)), round(8*math.sin(i*math.pi/3))) for i in range(6)]


CINDER, SLAG, IRON, BLOOD, FORGE = ("sincrown:"+n for n in (
    "cinder_frame", "fissure_bricks", "fissure_pillar", "blood_crystal_cluster", "blood_summon_altar"))
BASALT, CHAIN, ANVIL = "minecraft:basalt", "minecraft:chain", "minecraft:anvil"
FISSURE_INK = {CINDER:"#67363C", SLAG:"#804144", IRON:"#D87763", BLOOD:"#FF3829", FORGE:"#FF9F2B",
               BLACK:"#30202A", WALL:"#765F64", STAIR:"#FFC7B2", CHEST:"#FFF2CC", BASALT:"#47404A",
               CHAIN:"#A7A2AD", ANVIL:"#F3A03D"}
B_FRAME, B_BRICK, B_PILLAR, B_CRYSTAL, B_ALTAR = ("sincrown:"+n for n in (
    "banquet_frame", "banquet_bricks", "banquet_pillar", "amber_honey_cluster", "feast_summon_altar"))
BANQUET_INK = {B_FRAME:"#51250C", B_BRICK:"#925525", B_PILLAR:"#FFDE99", B_CRYSTAL:"#E88530",
               B_ALTAR:"#FFF0B5", BLACK:"#1A110B", STAIR:"#FFEBC8", CHEST:"#FF9810"}
COVER = list(product((-6,6), repeat=2))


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
        self.banquet = name in ("banquet_cellar", "star_feast_sanctum")
        self.fissure = name in ("slag_bastion", "anvil_sanctum")
        self.gold = name in ("sealed_vault_tower", "gilded_sanctum")

    def put(self, x, y, z, block, **props):
        assert max(abs(x),abs(z)) <= self.r and y>=0
        if self.banquet:
            block = {STONE:B_BRICK,BRICK:B_FRAME}.get(block,block)
        if self.fissure:
            block = {STONE: SLAG, BRICK: BASALT}.get(block, block)
        if self.gold:
            block = {STONE: GOLD, BRICK: FRAME}.get(block, block)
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
        cells=self.write_template()
        floor_plans(cells,self.r,layers,BANQUET_INK if self.banquet else FISSURE_INK if self.fissure else TREASURY_INK if self.gold else INK,PREVIEWS/(self.name+".png"))
        self.worldgen()

    def write_template(self):
        palette, entries = {}, []
        def ints(seq):
            return nb.List[nb.Int](map(nb.Int,seq))
        for (x,y,z),state in sorted(self.blocks.items(),key=lambda kv:kv[0][1]):
            index = palette.setdefault(state,len(palette))
            entry = nb.Compound(pos=ints((x+self.r,y,z+self.r)),state=nb.Int(index))
            if state[0]==CHEST:
                entry["nbt"]=nb.Compound(id=nb.String(CHEST), LootTable=nb.String("sincrown:chests/"+self.name))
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
        return validate(dest)

    def worldgen(self):
        root=DATA/"worldgen"
        n="sincrown:"+self.name
        write_json(root/"template_pool"/(self.name+".json"),{
            "name":n,"fallback":"minecraft:empty","elements":[{"weight":1,"element":{
            "element_type":"minecraft:single_pool_element","location":n,"processors":{"processors":[]},
            "projection":"rigid"}}]})
        write_json(root/"structure"/(self.name+".json"),{"type":"minecraft:jigsaw",
            "biomes":"sincrown:rot_banquet" if self.banquet else "sincrown:cinder_fissure" if self.fissure else "sincrown:sunken_treasury" if self.gold else "sincrown:mirror_rift","step":"surface_structures","spawn_overrides":{},
            "terrain_adaptation":"none","start_pool":n,"size":1,"start_height":{"absolute":64},
            "max_distance_from_center":48,"use_expansion_hack":False})
        tower=self.name in ("mirror_watchtower", "sealed_vault_tower", "slag_bastion", "banquet_cellar")
        placement={"type":"minecraft:random_spread","spacing":7 if tower else 13,"separation":4 if tower else 8,
                   "salt":6245117 if tower else 882751}
        if self.banquet: placement["salt"] += 91337
        if self.fissure: placement["salt"] += 61879
        if self.gold: placement["salt"] += 30179
        if tower:
            placement["exclusion_zone"]={"other_set":"sincrown:star_feast_sanctum" if self.banquet else "sincrown:anvil_sanctum" if self.fissure else "sincrown:gilded_sanctum" if self.gold else "sincrown:mirror_sanctum","chunk_count":3}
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


def sealed_tower():
    t = Island("sealed_vault_tower", 9)
    t.plinth(9)
    put = t.put
    for y in range(5, 29):
        put(0,y,0,PIER)
        h = (y-5)%6
        for x,z in product(range(-6,7), repeat=2):
            r = max(abs(x),abs(z))
            if h == 5 and 3 <= r <= 6:
                put(x,y,z,FRAME if r == 6 else GOLD)
            if r != 6: continue
            # Three high arches per face. Vault keystones carry a bright crystal.
            a = min(abs(x),abs(z))
            if a in (2,6): put(x,y,z,FRAME if h in (0,5) else PIER)
            elif h == 4 and a in (1,3,5): put(x,y,z,FRAME)
            elif h == 0 and (y > 5 or a > 1): put(x,y,z,GOLD)
        if h == 5:
            for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
                for u in range(-7,8):
                    put(7*dx+u*dz,y,7*dz+u*dx,FRAME if u%2 else GOLD)
                    if u in (-6,0,6): put(7*dx+u*dz,y+1,7*dz+u*dx,GEM)
    for x,y,z,face in spiral():
        if face:
            put(x,y,z,STAIR,facing=face,half="bottom",shape="straight",waterlogged="false")
            put(x,y-1,z,FRAME)
        else: put(x,y,z,GOLD)
    gap = {(x,z) for x,y,z,_ in spiral() if y>=25}
    for x,z in product(range(-2,3),repeat=2):
        if (x,z) not in gap: put(x,28,z,GOLD)
    put(0,29,0,CHEST,facing="south",type="single",waterlogged="false")
    # Open rooftop pavilion, with stepped eaves and a gilded crown.
    for x,z in product(range(-6,7),repeat=2):
        r = max(abs(x),abs(z))
        if r == 6: put(x,29,z,WALL)
        if abs(x)==abs(z)==4:
            for y in range(29,35): put(x,y,z,PIER)
        y = 34 + (6-r)//2
        put(x,y,z,FRAME if r%2 == 0 else GOLD)
        if r == 6 and abs(x)==abs(z): put(x,y+1,z,GEM)
    for y in (38,39): put(0,y,0,PIER)
    put(0,40,0,GEM)
    t.export([(0,3),(4,4),(5,9),(10,15),(16,21),(22,24),(25,28),(29,33),(34,40)])


def scales():
    s = Island("gilded_sanctum", 15)
    s.plinth(15)
    put = s.put
    put(0,5,0,SCALE)
    for x,z in COLUMNS:
        for dx,dz in product((-1,0,1), repeat=2):
            if dx*dz: continue
            put(x+dx,5,z+dz,FRAME)
            put(x+dx,6,z+dz,GOLD)
            put(x+dx,13,z+dz,GOLD)
            if dx or dz: put(x+dx,14,z+dz,GEM)
        for y in range(5,17): put(x,y,z,FRAME if y in (7,12,15) else PIER)
        put(x,17,z,GEM)
    # The gallery overhangs the running lane; two mirrored, two-wide flights reach it.
    for x,z in product(range(-15,16), repeat=2):
        d = math.hypot(x,z)
        if 11.5 <= d <= 15.42:
            put(x,10,z,FRAME if d < 12.5 or d > 14.4 else GOLD)
            if d > 14.4 and min(abs(x),abs(z)) > 1:
                put(x,11,z,WALL)
                if abs(x)+abs(z)==21: put(x,12,z,GEM)
    for sign in (-1,1):
        for a in (12,13):
            for k in range(6):
                x,z,y = sign*a, sign*(k-5), 5+k
                for air in range(1,4): s.blocks.pop((x,y+air,z),None)
                put(x,y,z,STAIR,facing="south" if sign>0 else "north",half="bottom",shape="straight",waterlogged="false")
                if k: put(x,y-1,z,FRAME)
    for sx,sz in product((-1,1), repeat=2):
        for a,b in ((6,12),(12,6)):
            for y in range(5,10):
                put(a*sx,y,b*sz,FRAME if y in (5,9) else PIER)
            for d in (-1,1):
                put((a+d)*sx,9,b*sz,GOLD)
                put(a*sx,9,(b+d)*sz,GOLD)
    s.export([(0,3),(4,4),(5,6),(7,8),(9,9),(10,10),(11,12),(13,14),(15,17)])


def slag_bastion():
    s = Island("slag_bastion", 10)
    s.plinth(10)
    put = s.put
    for y in range(5, 29):
        for x,z in product(range(-7,8), repeat=2):
            a,b = sorted((abs(x),abs(z)))
            if b == 7:
                if a <= 1 and y < 9: continue
                if a in (3,4) and y%8 in (0,1,2): continue
                mat = IRON if a in (2,6) else CINDER if y%8 in (3,4) else BASALT
                put(x,y,z,mat)
            elif y == 28 and not (-3 <= x <= -1 and z <= 0 and z >= -4):
                put(x,y,z,SLAG)
        if y in (12,20):
            for x,z in product(range(-5,6), (-6,-5) if y==12 else (4,5,6)):
                put(x,y,z,SLAG)
        if y % 8 == 4:
            for i in range(-7,8):
                for x,z in ((i,8),(i,-8),(8,i),(-8,i)): put(x,y,z,BASALT if i%3 else CINDER)
    for i in range(24):
        north = i//8 != 1
        for lane in (1,2,3):
            x,z = (-lane,3-i%8) if north else (lane,i%8-4)
            put(x,5+i,z,STAIR, facing="north" if north else "south",half="bottom",shape="straight",waterlogged="false")
            put(x,4+i,z,BASALT)
    for sx,sz in product((-1,1), repeat=2):
        for x,z in ((sx*6,sz*6),(sx*7,sz*6),(sx*6,sz*7)):
            for y in range(4,34): put(x,y,z,IRON if y%8 != 4 else CINDER)
            put(x,34,z,BLOOD)
        for x,z in ((sx*8,sz*4),(sx*4,sz*8)):
            for y in range(6,28): put(x,y,z,CHAIN,axis="y",waterlogged="false")
            put(x,5,z,BLOOD)
    for x,z in product(range(-7,8), repeat=2):
        if max(abs(x),abs(z)) == 7 and min(abs(x),abs(z)) < 6: put(x,29,z,WALL)
    put(0,29,0,CHEST,facing="north",type="single",waterlogged="false")
    for x in (-1,1): put(x,29,0,ANVIL,facing="north")
    s.export([(4,4),(5,12),(13,20),(21,27),(28,28),(29,34)])


def anvil_sanctum():
    s = Island("anvil_sanctum",18)
    s.plinth(18)
    put = s.put
    for x,z in product(range(-18,19),repeat=2):
        d = math.hypot(x,z)
        if 16.2 <= d <= 18.42 and min(abs(x),abs(z)) > 1:
            # Split the outer rim into teeth, with four uninterrupted causeways.
            h = 2 + (3*abs(x)+abs(z))%5
            for y in range(5,5+h): put(x,y,z,BASALT if y!=6 else CINDER)
            if h == 6: put(x,5+h,z,BLOOD)
        if 14.6 < d < 16.2 and min(abs(x),abs(z)) > 2:
            for y in range(5): put(x,y,z,AIR)
    for x,z in COVER:
        for i,k in product(range(-1,2),repeat=2):
            for y in range(5,15): put(x+i,y,z+k,IRON if y not in (11,14) else CINDER)
            if i*k: put(x+i,15,z+k,BLOOD)
        for y in range(15,18): put(x,y,z,BASALT)
        put(x,18,z,BLOOD)
    put(0,5,0,FORGE)
    s.export([(0,3),(4,4),(5,5),(6,10),(11,14),(15,18)])


def cellar_steps():
    for i in range(24):
        north = i//8 != 1
        for lane in (2,3,4):
            x,z = (-lane,3-i%8) if north else (lane,i%8-4)
            yield x,5+i,z,"north" if north else "south"


def banquet_cellar():
    s = Island("banquet_cellar",13)
    s.plinth(13)
    for x,z in product(range(-9,10),repeat=2):
        a,b = sorted((abs(x),abs(z)))
        if b==9:
            for y in range(5,33):
                if a<=1 and y<=10 or 3<=a<=5 and y%8 in (0,1,2): continue
                s.put(x,y,z,B_PILLAR if a in (2,6,9) else B_FRAME if y%8==4 else B_BRICK)
            if a in (2,6,9): s.put(x,33,z,B_CRYSTAL)
        elif not (-4<=x<=-2 and -4<=z<=3): s.put(x,28,z,B_BRICK)
    for y,z0 in ((12,-7),(20,4)):
        for x,z in product(range(-5,6),range(z0,z0+3)): s.put(x,y,z,B_BRICK)
    for x,y,z,face in cellar_steps():
        s.put(x,y,z,STAIR,facing=face,half="bottom",shape="straight",waterlogged="false")
        s.put(x,y-1,z,B_FRAME)
    for x,z in product((-7,7),repeat=2):
        for y in range(5,35):s.put(x,y,z,B_PILLAR)
        s.put(x,35,z,B_CRYSTAL)
    s.put(0,29,0,CHEST,facing="north",type="single",waterlogged="false")
    s.export([(4,4),(5,12),(13,20),(21,27),(28,28),(29,35)])


def star_feast_sanctum():
    s=Island("star_feast_sanctum",18)
    s.plinth(18)
    for x,z in product(range(-18,19),repeat=2):
        radius=math.hypot(x,z)
        if 15.5<radius<18.4 and min(abs(x),abs(z))>2:
            h=round((radius-15.5)*2)
            for y in range(5,5+h): s.put(x,y,z,B_FRAME if y==4+h else B_BRICK)
            if h>=4 and (x+z)%6==0:s.put(x,5+h,z,B_CRYSTAL)
    for x,z in COVER:
        for i,k,y in product((-1,0,1),(-1,0,1),range(5,15)):
            s.put(x+i,y,z+k,B_PILLAR if y!=13 else B_FRAME)
        s.put(x,15,z,B_CRYSTAL)
    s.put(0,5,0,B_ALTAR)
    s.export([(4,4),(5,5),(6,12),(13,15)])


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
    facing={}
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
        if name==STAIR: facing[x-r,y,z-r]=str(state["Properties"]["facing"])
        if name==CHEST: check(b["nbt"]["LootTable"]=="sincrown:chests/"+path.stem,"wrong tower chest")
        check((x,y,z) not in seen,"overlapping blocks")
        seen.add((x,y,z))
        if name!=AIR: cells[x-r,y,z-r]=name
    if path.stem in ("stopped_clocktower", "eternal_belfry"):
        from .slumber_structures import check_template
        check_template(path.stem, size, cells, facing, check)
    elif path.stem in ("mirror_watchtower", "sealed_vault_tower"):
        gold = path.stem == "sealed_vault_tower"
        check(list(cells.values()).count(CHEST)==1, "chest count")
        check(size==(19,41 if gold else 43,19),"tower dimensions")
        check(cells.get((0,29,0))==CHEST and (0,30,0) not in cells,"chest blocked")
        previous=(2,4,2)
        for x,y,z,face in spiral():
            check(cells.get((x,y,z))==(STAIR if face else GOLD if gold else BRICK),f"stair missing {x,y,z}")
            check(all((x,y+i,z) not in cells for i in (1,2,3)),f"low ceiling {x,y,z}")
            px,py,pz=previous
            check(abs(px-x)+abs(pz-z)==1 and y-py==int(face is not None),"broken helix")
            previous=x,y,z
        check(all((1,y,z) not in cells for z in range(3,8) for y in (5,6)),"entrance blocked")
        check(all((x,28,2) in cells and (x,29,2) not in cells for x in range(3)),"top landing")
    elif path.stem=="slag_bastion":
        check(size==(21,35,21) and list(cells.values()).count(CHEST)==1 and cells.get((0,29,0))==CHEST
              and (0,30,0) not in cells and cells.get((1,29,0))==ANVIL, "anvil chest")
        for lane in (1,2,3):
            for y in range(5,29):
                going_back = 13<=y<=20
                x,z = (lane,y-17) if going_back else (-lane,3-(y-5)%8)
                check(cells.get((x,y,z))==STAIR and facing[x,y,z]==("south" if going_back else "north"),"step or facing")
                check(all((x,y+k,z) not in cells for k in (1,2,3)),f"headroom {x,y,z}")
        for y,z in ((4,4),(12,-5),(20,4),(28,-5)):
            check(all((x,y,z) in cells and all((x,y+k,z) not in cells for k in (1,2,3)) for x in range(-3,4)),"landing")
        check(all((0,28,z) in cells and (0,29,z) not in cells and (0,30,z) not in cells for z in range(-5,0)),"chest path")
    elif path.stem=="banquet_cellar":
        check(cells.get((0,29,0))==CHEST and list(cells.values()).count(CHEST)==1 and (0,30,0) not in cells,"cellar chest")
        for x,y,z,face in cellar_steps():
            check(facing.get((x,y,z))==face and all((x,y+i,z) not in cells for i in range(1,6)),"stair headroom")
        for y,z0 in ((12,-7),(20,4),(28,-7)):
            for x,z in product(range(-4,5),range(z0,z0+3)):
                check((x,y,z) in cells and all((x,y+i,z) not in cells for i in range(1,6)),"landing headroom")
    elif path.stem=="star_feast_sanctum":
        check(cells.get((0,5,0))==B_ALTAR and list(cells.values()).count(B_ALTAR)==1,"star altar")
        for x,z in COVER:
            check(all(cells.get((x+i,y,z+k))==B_PILLAR for i,k,y in product((-1,0,1),(-1,0,1),range(5,13))),"cover")
        floor={(x,z) for x,y,z in cells if y==4 and all((x,h,z) not in cells for h in range(5,11))}
        check(all((x,z) in floor for x,z in product(range(-15,16),repeat=2) if 10.5<=math.hypot(x,z)<=15),"raceway")
        connected(floor,check)
    elif path.stem=="anvil_sanctum":
        check(size==(37,26,37) and cells.get((0,5,0))==FORGE and list(cells.values()).count(FORGE)==1,"arena focus")
        floor={(x,z) for x,y,z in cells if y==4 and all((x,h,z) not in cells for h in (5,6,7))}
        for x,z in COVER:
            check(all(cells.get((x+i,h,z+k))==IRON for i,k,h in product((-1,0,1),(-1,0,1),range(5,11))),"thin cover")
            check(all((x//6*i,z//6*k) in floor for i,k in product((8,9),repeat=2)),"shelter blocked")
        check(all((x,z) in floor for x,z in product(range(-14,15),repeat=2) if 10.5<=math.hypot(x,z)<=14.5),"broken ring")
        check(all((0,i) in floor and (i,0) in floor for i in range(-18,19) if i),"blocked crossing")
        connected(floor,check)
    elif path.stem=="gilded_sanctum":
        check(size==(31,26,31) and cells.get((0,5,0))==SCALE and list(cells.values()).count(SCALE)==1,"arena focus")
        for x,z in COLUMNS:
            check(cells[x,10,z]==PIER and all((x+i,6,z+j) in cells for i,j in ((1,0),(-1,0),(0,1),(0,-1))),"cover")
        for sign in (-1,1):
            for k in range(6):
                x,z,y = sign*12,sign*(k-5),5+k
                check(cells.get((x,y,z))==STAIR and all((x,y+i,z) not in cells for i in (1,2,3)),"gallery stairs")
        floor={(x,z) for x,y,z in cells if y==4 and all((x,h,z) not in cells for h in (5,6,7))}
        check(all((x,z) in floor for x,z in product(range(-11,12),repeat=2) if 9.5<=math.hypot(x,z)<=11.5),"blocked circuit")
        connected(floor,check)
    elif path.stem=="mirror_sanctum":
        check(size==(35,26,35),"arena dimensions")
        check(cells.get((0,5,0))==ALTAR,"missing summoning focus")
        for x,z in product((-6,6),repeat=2):
            check(all((x+i,y,z+j) in cells for i,j,y in product(range(-1,2),range(-1,2),range(5,11))),"thin cover")
        floor={(x,z) for x,y,z in cells if y==4 and all((x,h,z) not in cells for h in (5,6,7))}
        check(all((0,i) in floor and (i,0) in floor for i in range(-17,18) if i),"blocked approach")
        connected(floor,check)
    return cells


def connected(floor,check):
    todo=[(0,1)]
    while todo:
        x,z=todo.pop()
        if (x,z) in floor:
            floor.remove((x,z))
            todo.extend(((x+1,z),(x-1,z),(x,z+1),(x,z-1)))
    check(not floor,"isolated arena floor")



def build():
    tower()
    sanctum()
    sealed_tower()
    scales()
    slag_bastion()
    anvil_sanctum()
    banquet_cellar()
    star_feast_sanctum()
    from .slumber_structures import stopped_clocktower, eternal_belfry
    stopped_clocktower()
    eternal_belfry()
