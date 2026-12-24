"""Moloch: an iron foundry carried on four burned arthropod legs."""
from math import sin, cos, pi, tau
import numpy as np
from . import anim_builder as anim
from .geo_builder import GeoBuilder
from .common import ASSETS, PREVIEWS, read_json
from .preview_renderer import render, sheet, transform
from .sanctum import pose, ease

BOSS = 'blood_furnace_behemoth'
IRON, MEAT, BONE, HOT, COAL = 'coke', 'sinew', 'bone', 'ember', 'boil'
RUST = 'antique'


def beast():
    g = GeoBuilder(BOSS,128,model_space=True,compact=True)
    b,c = g.bone,g.cube
    b('root',(0,14,4))
    c('root',(0,16,6),(23,13,28),IRON)
    b('belly',(0,18,0),'root')
    c('belly',(0,20,-1),(20,13,22),MEAT)
    b('thorax',(0,21,5),'belly')
    c('thorax',(0,33,3),(26,26,23),IRON,(11,0,0))
    c('thorax',(0,39,7),(23,18,22),MEAT,(26,0,0))
    b('spine',(0,26,12),'thorax')
    for i in range(6):
        c('spine',(0,20+4*i,19-.36*i),(9-i,5,7),BONE,(22,0,0))
        c('spine',(0,22+4*i,22-.36*i),(3,3,7),IRON,(-28,0,0))
    # The flue, not a head: an annular, charred lip with a deep throat.
    b('flue',(0,43,0),'thorax')
    c('flue',(0,49,-2),(14,13,14),IRON,(-10,0,0))
    c('flue',(0,55,-3),(10,2,10),HOT)
    for i in range(8):
        a=i*pi/4
        c('flue',(6.4*sin(a),56+i%3,6.4*cos(a)-3),(6,7+i%3,3),IRON,(9,45*i,0))
    c('spine',(0,44,19),(10,10,8),'sunfire',(0,0,45))
    b('chains',(0,48,-2),'thorax')
    for i in range(12):
        a=i*pi/6
        c('chains',(8*sin(a),51+i%2,8*cos(a)-2),(6,3,2),RUST,(0,i*30,i%2*34-17))
    for s,side in ((-1,'left'),(1,'right')):
        for i in range(7):
            c('chains',(s*(12-i*1.65),48-i*.7,6+2.7*i),(3,4,5),RUST,(23,i%2*30,25*s))
        # Hooks pierce the raw compound eyes; each glint sits on a separate facet.
        eye='eye_'+side
        b(eye,(s*10,44,-6),'thorax')
        c(eye,(s*11,45,-8),(9,9,10),MEAT,(12,0,s*21))
        for x,y in ((0,0),(3,1),(-2,3),(1,-3),(-3,-1)):
            c(eye,(s*(11+x),45+y,-13),(3,3,3),'ruby',(0,0,45))
            c(eye,(s*(11+x),45+y,-14.5),(1,2,1),IRON)
        c(eye,(s*16,46,-9),(2,11,3),RUST,(0,0,-s*18))
        c(eye,(s*15,51,-10),(5,2,3),IRON,(0,0,s*17))
        c('thorax',(s*12,32,-7),(6,22,11),MEAT,(0,0,-s*9))
        door='rib_'+side
        b(door,(s*13,31,-15),'thorax')
        c(door,(s*13,31,-15),(3,23,4),IRON)
        for i in range(5):
            y=21+5*i
            c(door,(s*12.7,y,-16),(4,4,4),RUST,(0,0,45))
            c(door,(s*12.7,y,-18.4),(2,2,1),HOT)
            c(door,(s*7.7,y,-17),(11,3,4),BONE,(0,-s*12,s*(i-2)*9))
            c(door,(s*3,y-(i-2)*1.6,-18),(4,2,3),BONE,(0,0,s*33))
    b('heart',(0,31,-11),'thorax')
    c('heart',(0,31,-11),(12,13,9),COAL,(0,0,45))
    for s in (-1,1):
        c('heart',(s*3,34,-11),(7,8,8),COAL,(0,0,s*28))
        c('heart',(s*4,32,-15),(2,8,2),HOT,(0,0,-s*28))
    c('heart',(0,30,-15),(7,8,2),'sunfire',(0,0,45))
    for i in range(3):
        x = (i-1)*9
        pipe=f'pipe_{i}'
        b(pipe,(x,40,11),'thorax',(28+5*(i%2),0,-x*2))
        c(pipe,(x,50,11),(6,23,6),BONE)
        for y in (45,54,60): c(pipe,(x,y,11),(8,3,8),RUST)
        c(pipe,(x,62,11),(5,1,5),HOT)
    # Piston arm and a chipped, riveted anvil.
    b('hammer_arm',(-14,38,-4),'thorax')
    c('hammer_arm',(-18,32,-6),(12,19,14),MEAT,(17,0,-19))
    c('hammer_arm',(-20,25,-10),(10,17,11),IRON,(24,0,-7))
    for i in range(3):
        c('hammer_arm',(-22,27+i*5,-11),(6,4,6),COAL,(16,0,27))
    b('anvil',(-21,20,-13),'hammer_arm')
    c('anvil',(-21,14,-16),(12,15,12),MEAT,(18,0,0))
    for y in (7,18): c('anvil',(-21,y,-17),(15,5,18),IRON)
    for i in range(4):
        c('anvil',(-27+i*4,11,-22),(2,10,3),HOT,(0,0,-15))
        c('anvil',(-27+i*4,7,-26),(2,2,2),RUST)
    c('anvil',(-21,5,-27),(13,3,7),IRON,(11,0,0))
    b('socket',(14,38,-5),'thorax')
    c('socket',(17,34,-7),(10,14,12),IRON,(24,0,18))
    c('socket',(19,30,-10),(10,9,10),COAL)
    for i in range(3):
        name=f'tendril_{i}'
        b(name,(19,30,-10),'socket')
        for j in range(7):
            a=i*tau/3+j*.58
            x,y,z=20+cos(a)*(3+j*.42),29-j*3.2,-11-j*1.55+sin(a)*(3+j*.42)
            c(name,(x,y,z),(4,6,4),MEAT if j%2==0 else BONE,(23,0,-26*sin(a)))
        c(name,(x,y-3,z-2),(3,7,3),BONE,(33,0,0))
        c(name,(x,y-5,z-5),(2,3,6),IRON,(18,0,0))
        c(name,(x,y-3,z-8),(2,4,2),HOT,(-20,0,0))
    for i in range(4):
        s,front = (-1 if i%2==0 else 1), (-1 if i<2 else 1)
        leg=f'leg_{i}'
        z=12+front*10
        b(leg,(s*9,16,z),'root')
        c(leg,(s*14,15,z),(15,9,10),MEAT,(0,0,24*s))
        c(leg,(s*20,16,z),(9,8,10),IRON,(0,0,29*s))
        c(leg,(s*23,10,z+front*2),(7,15,7),BONE,(-front*18,0,s*23))
        c(leg,(s*26,5,z+front*4),(8,7,9),IRON)
        for j in (-1,1): c(leg,(s*26+j*2,2,z+front*7),(3,4,7),IRON)
    return g


def motions():
    idle,crawl,smash,stab,flay,drain,blast,leap,down = clips = [
        anim.Animation(name,span,name in ('idle','crawl')) for name,span in (
            ('idle',3),('crawl',1.2),('anvil_smash',1.8),('claw_impale',1.4),('self_flay',6),
            ('umbilical_drain',6),('blood_eruption',1),('feral_lunge',3),('staggered',5))]
    for clip in clips:
        for s,name in ((-1,'left'),(1,'right')):
            def angle(t):
                if clip==drain: return 100*ease(t*7)
                if clip==down: return 109*ease(t*11)
                if clip==blast: return 104*(1-ease(t*4))
                if clip==flay: return 2+2*sin(12*tau*t)
                return 10+7*sin(tau*t*2)
            clip.track('rib_'+name,'rotation',lambda t:(0,-s*angle(t),0),48)
            clip.track('eye_'+name,'rotation',lambda t:(s*6*sin(tau*t*2),3*sin(6*tau*t),0))
        for i in range(3):
            clip.track(f'pipe_{i}','rotation',lambda t:(4*sin(tau*t*3+i),0,3*cos(tau*t*3+i)))
            clip.track(f'tendril_{i}','rotation',lambda t:(6*sin(tau*t*3+i),i*2,3*cos(tau*t*2+i)),36)
        for s,arm in ((-1,'hammer_arm'),(1,'socket')):
            clip.track(arm,'position',lambda t:(s*3.1,0,-5),1)
        peak = clip in (down,drain)
        clip.track('heart','scale',lambda t:(1+(.22 if peak else .052)*(.5+.5*sin(tau*(5*t+6*t*t if peak else 4*t))),)*3,120 if peak else 40)
        # Move through the doors only after the bone tips have cleared the heart.
        clip.track('heart','position',lambda t:(0,0,3.8-9.8*ease(t*7-1) if peak else 3.8),60)
    idle.track('thorax','position',anim.breathe(1.3))
    idle.track('flue','rotation',lambda t:(4*sin(tau*t*2),0,0))
    crawl.track('thorax','rotation',lambda t:(1,4*sin(tau*t),0))
    for i in range(4):
        sign = 1 if i in (0,3) else -1
        crawl.track('leg_'+str(i),'position',lambda t:(0,3*max(0,sign*sin(tau*t)),3*sign*cos(tau*t)),24)
        leap.track('leg_'+str(i),'position',lambda t:(0,3*abs(sin(tau*t*3)),sign*3*sin(tau*t*3)),60)
    smash.track('hammer_arm','rotation',pose((0,0,0,0),(.15,55,14,-14),(.32,57,-32,0),(.52,114,0,-9),(.667,-5,0,0),(1,0,0,0)),36)
    smash.track('anvil','rotation',lambda t:(9*sin(pi*t),0,0))
    stab.track('socket','rotation',pose((0,0,0,0),(.36,60,0,12),(.72,-4,0,0),(1,0,0,0)),28)
    flay.track('socket','rotation',pose((0,0,0,8),(.12,50,0,8),(.19,26,24,8),(.27,24,0,8),(1,0,0,8)),80)
    flay.track('spine','scale',lambda t:(1+.1*sin(tau*t*8),1,1),90)
    drain.track('thorax','position',lambda t:(0,2*ease(t*6)+.6*sin(tau*12*t),0),96)
    blast.track('thorax','position',lambda t:(0,5*sin(pi*t),0))
    leap.track('belly','position',lambda t:(0,5*abs(sin(pi*t*3)),0),60)
    leap.track('hammer_arm','rotation',lambda t:(32*abs(sin(pi*t*3)),0,0),60)
    down.track('belly','position',lambda t:(0,-2.5*ease(t*8),0))
    for clip in (drain,down,blast):
        def spread(t): return (1-ease(t*3-1)) if clip==blast else ease(t*12)
        for s,name in ((-1,'hammer_arm'),(1,'socket')):
            clip.track(name,'rotation',lambda t:(20*spread(t),0,s*(6+32*spread(t))))
    for clip in clips:
        for s,name in ((-1,'hammer_arm'),(1,'socket')):
            if 'rotation' not in clip.bones[name]: clip.track(name,'rotation',lambda t:(0,0,8*s),1)
    return clips


def auxiliary(pylon):
    g=GeoBuilder('flesh_pylon' if pylon else 'boiling_vesicle',64,model_space=True,compact=True)
    b,c = g.bone,g.cube
    b('base',(0,0,0))
    h=32 if pylon else 12
    if pylon:
        c('base',(0,14,0),(10,28,10),MEAT)
        for i in range(6):
            a=i*tau/6
            c('base',(7*cos(a),11,7*sin(a)),(4,21,4),IRON,(0,-60*i,12))
            c('base',(6*cos(a),20,6*sin(a)),(3,34,3),HOT,(0,-60*i,6))
    else: c('base',(0,4,0),(10,7,10),IRON)
    b('bladder',(0,h,0),'base')
    c('bladder',(0,h,0),(13,14,13),COAL,(0,0,25))
    for i in range(6):
        a=i*tau/6
        name=f'thorn_{i}'
        b(name,(5*cos(a),h-6,5*sin(a)),'base')
        c(name,(7*cos(a),h-3,7*sin(a)),(4,12,4),BONE,(0,-60*i,-18))
        c(name,(8*cos(a),h+4,8*sin(a)),(2,8+i%2*4,2),IRON,(0,-60*i,12))
        c('bladder',(7*cos(a),h+2,7*sin(a)),(2,8,2),HOT,(0,-60*i,30))
    pulse=anim.Animation('idle',1.2)
    pulse.track('bladder','scale',lambda t:(1+.14*sin(tau*t*2),)*3,24)
    for i in range(6): pulse.track(f'thorn_{i}','rotation',lambda t:(0,0,4*sin(tau*t*2+i)))
    return g,pulse


def check_motion(geometry, clips):
    """Transform inflated cuboids through every pivot; include both endpoints even for loops."""
    pairs = [('rib_left','rib_right'), ('heart','anvil'), ('eye_left','eye_right'),
             ('anvil','leg_0'), ('anvil','thorax'), ('leg_0','leg_2'), ('leg_1','leg_3'),
             ('heart','rib_left'), ('heart','rib_right'), ('rib_left','anvil'), ('anvil','eye_left'),
             ('leg_2','leg_3'), ('leg_0','leg_1'), ('flue','heart'), ('flue','pipe_1'),
             ('pipe_0','pipe_1'), ('pipe_1','pipe_2')]
    for i in range(3):
        pairs += [(f'tendril_{i}',other) for other in ('heart','anvil','leg_1','rib_right')]
    return sample_clearance(geometry, clips, pairs)


def sample_clearance(geometry, clips, pairs):
    bones = geometry['bones']
    corners = {}
    for bone in bones:
        boxes = []
        for cube in bone['cubes']:
            pad = cube.get('inflate',0)
            tx = transform(cube,{},0)
            pts = np.indices((2,2,2)).reshape(3,8).T * (np.array(cube['size'])+2*pad) + cube['origin']-pad
            boxes.append(pts @ tx[:3,:3].T + tx[:3,3])
        corners[bone['name']] = np.array(boxes)
    stats = {}
    for key,clip in clips.items():
        count = round(20*clip['animation_length'])+1
        floor, deepest = float('inf'), 0
        for tick in range(count):
            matrices, boxes = {}, {}
            for bone in bones:
                n = bone['name']
                m = matrices.get(bone.get('parent'),np.eye(4)) @ transform(bone,clip['bones'].get(n,{}),tick/20)
                matrices[n] = m
                pts = corners[n] @ m[:3,:3].T + m[:3,3]
                boxes[n] = pts.min(1),pts.max(1)
                low = pts[...,1].min()
                floor = min(floor,low)
                if low < -.05:
                    raise ValueError(f'{key} tick {tick}: {n} below floor {low:.2f}')
            for a,b in pairs:
                lo,hi = boxes[a]
                left,right = boxes[b]
                overlap = np.minimum(hi[:,None],right) - np.maximum(lo[:,None],left)
                depth = overlap.min(2).max()
                deepest = max(deepest,depth)
                # Exclude mating joints. More than two model pixels along all three axes
                # on these separate parts indicates real intrusion, not a grazing AABB.
                if depth > 2:
                    raise ValueError(f'{key} tick {tick}: {a}/{b} overlap {depth:.2f}')
        stats[key.split('.')[-1]] = (count, float(floor), float(deepest))
    return stats


def build():
    rig=beast()
    paths=rig.export(ASSETS,shell_limit=17)
    clips=motions()
    motion=anim.export(ASSETS,rig,*clips)
    check_motion(read_json(paths[0])['minecraft:geometry'][0],read_json(motion)['animations'])
    textures=list(paths[1:])
    for clip,t in zip(clips,(.7,.32,.5,.5,1.14,3.8,.24,.46,1.5),strict=True):
        render(*paths,PREVIEWS/f'{rig.name}_{clip.name}.png',motion,f'animation.{rig.name}.{clip.name}',t,cell=360)
    for pylon in (False,True):
        rig,pulse=auxiliary(pylon)
        paths=rig.export(ASSETS,shell_limit=6)
        textures.extend(paths[1:])
        motion=anim.export(ASSETS,rig,pulse)
        render(*paths,PREVIEWS/f'{rig.name}.png',motion,time=.18,cell=290)
    sheet(textures,PREVIEWS/'fissure_boss_atlas.png',2)


if __name__=='__main__':
    build()
