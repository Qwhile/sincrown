"""Mammon, with hinged vault doors, a wax lock and six orbiting weights. Front is -Z."""
from math import cos, sin, tau, pi
from .common import ASSETS, PREVIEWS, read_json
from .geo_builder import GeoBuilder
from . import anim_builder as anim
from .preview_renderer import render, sheet
from .sanctum import pose, ease, check_motion as check_bounds

O, B, F, W, R = 'blackgold', 'brass', 'sunfire', 'wax', 'ruby'


def sovereign():
    g = GeoBuilder("gilded_sovereign", 128, model_space=True)
    b, c = g.bone, g.cube
    b('root', (0,21,0))
    b('thorax', (0,22,0), 'root')
    c('root',(0,21,0),(15,6,10),O)
    c('root',(0,22,0),(16,2,11),B)
    c('root',(0,22,-5.9),(5,5,2),O,(0,0,45))
    c('root',(0,22,-7),(3,3,1),F,(0,0,45))
    c('thorax',(0,31,1.4),(15,16,8),O)
    c('thorax',(0,39,.5),(19,5,10),B)
    c('thorax',(0,39.5,-.1),(18,3,11),O)
    c('thorax',(0,26,-3),(15,3,5),B)
    b('crown_head',(0,41,0),'thorax')
    c('crown_head',(0,45,0),(10,10,9),O)
    c('crown_head',(0,49,0),(12,3,11),B)
    c('crown_head',(0,49,-5.7),(11,1,1),O)
    for x in range(-2,3):
        h = (7,4,6)[abs(x)]
        c('crown_head',(x*2.7,49+h/2,-4),(2,h,3),B,(0,0,-x*6))
        c('crown_head',(x*2.7,49.5+h/2,-5.54),(1,h-2,1),F if not x else O,(0,0,-x*6))
    c('crown_head',(0,49,-6.1),(3,3,1),R,(0,0,45))
    c('crown_head',(0,44,-5.4),(1,6,2),B)
    for s,side in ((-1,'left'),(1,'right')):
        c('crown_head',(s*2.4,45.35,-5.3),(4,1,1),R,(0,0,s*14))
        c('crown_head',(s*2.7,47,-5),(5,1,2),B,(0,0,s*14))
        c('crown_head',(s*4.5,44,-4),(2,7,3),B,(0,0,-s*12))
        c('crown_head',(s*5.3,50.8,2.4),(2,7,3),B,(12,0,-s*12))
        name='chest_door_'+side
        b(name,(s*7,33,-6.8),'thorax')
        c(name,(s*3.55,33,-7.4),(7,12,3),O)
        c(name,(s*6.65,33,-7.5),(2,13,3),B)
        c(name,(s*.7,33,-9),(1,11,1),B)
        for yy in (-1,1):
            c(name,(s*3.6,33+5.5*yy,-9),(6,1,1),B)
            c(name,(s*3.3,33+2*yy,-9.1),(6,1,1),B,(0,0,s*yy*36))
            c(name,(s*6.6,33+3*yy,-7),(3,2,4),O)
        c(name,(s*4,33,-9.2),(2,2,1),F,(0,0,45))
        leg='leg_'+side
        b(leg,(s*4,21,0),'root')
        c(leg,(s*4,12,0),(6,17,6),O)
        c(leg,(s*4,4,-.8),(7,7,9),O)
        c(leg,(s*4,2,-5.4),(7,2,1),B)
        c(leg,(s*4,8,-3.9),(5,5,2),B,(0,0,45))
    b('gold_heart',(0,33,-4.1),'thorax')
    c('gold_heart',(0,32.6,-4),(6,6,3),F,(0,0,45))
    for x in (-2,2): c('gold_heart',(x,34.5,-4.2),(4,4,3),F,(0,0,45))
    c('gold_heart',(0,33,-5.6),(3,3,1),B,(0,0,45))
    c('gold_heart',(0,33,-6.2),(2,2,1),F,(0,0,45))
    b('back_lock',(0,33,6),'thorax')
    for size,z,mat in ((11,5.9,B),(10,6.6,O),(9,7.5,W),(7,8.2,R)):
        c('back_lock',(0,33,z),(size,size,2),mat,(0,0,45))
    c('back_lock',(0,34,9.4),(3,3,1),O,(0,0,45))
    c('back_lock',(0,32,9.5),(1,4,1),O)
    for s in (-1,1):
        c('back_lock',(s*3.1,33,9.3),(1,3,1),R)
        c('back_lock',(s*5,33,8.6),(1,1,1),F)
        c('back_lock',(s*1.7,27,7),(2,6,1),W,(0,0,s*11))
    c('back_lock',(0,36.6,9.3),(2,1,1),R)
    for i in range(4):
        s=1 if i%2 else -1
        z=-1 if i<2 else 1
        name=f'robe_hem_{i}'
        b(name,(s*4,21,z*5),'root')
        c(name,(s*4,14,z*5),(7,14,2),W if z<0 else O)
        c(name,(s*7,14,z*6.2),(1,14,1),B)
        c(name,(s*4,9,z*6.2),(5,1,1),B,(0,0,s*22))
        c(name,(s*4,15,z*6.2),(3,3,1),B,(0,0,45))
    arms(g)
    halo(g)
    return g


def arms(g):
    b,c=g.bone,g.cube
    for s,arm,hand in ((-1,'maul_arm','sovereign_maul'),(1,'shield_arm','vault_buckler')):
        b(arm,(s*9,38,0),'thorax')
        c(arm,(s*13,32,-.5),(7,15,7),O,(10,0,s*12))
        c(arm,(s*13,38,.3),(11,8,10),O,(0,0,-s*13))
        for i in range(3):
            c(arm,(s*(12+i*2),40-i*2,-5.1),(8,2,2),B,(0,0,-s*24))
        c(arm,(s*15,42,.8),(4,8,5),B,(15,0,-s*35))
        c(arm,(s*15,27,-2),(8,8,8),B)
        c(arm,(s*15,27,-2.5),(9,5,8),O)
        c(arm,(s*15,23,-3.3),(7,5,6),O)
        b(hand,(s*15,23,-3.3),arm)
    m='sovereign_maul'
    c(m,(-15,19,-4),(3,24,3),B)
    c(m,(-15,31,-4),(5,4,5),O)
    c(m,(-15,10,-4),(15,9,9),O)
    c(m,(-15,10,-8.6),(7,7,2),B,(0,0,45))
    c(m,(-15,10,-9.7),(4,4,1),F,(0,0,45))
    for s in (-1,1):
        c(m,(-15+s*7,10,-4),(3,11,11),B)
        c(m,(-15+s*7,10,-9.8),(2,7,1),O)
        c(m,(-15+s*5,10,-9),(1,8,1),F)
    d='vault_buckler'
    c(d,(15,23,-8),(14,20,4),O)
    for s in (-1,1):
        c(d,(15+s*6.6,23,-9),(2,19,4),B)
        c(d,(15,23+s*9,-9),(12,2,4),B)
        c(d,(15+s*5,23,-10),(1,14,1),W)
    for w,z,mat in ((10,-10,B),(8,-11,O),(5,-12,W),(3,-13,R)):
        c(d,(15,23,z),(w,w,2),mat,(0,0,45))
    for i in range(8):
        a=tau*i/8
        c(d,(15+4.8*cos(a),23+4.8*sin(a),-12),(2,2,1),B,(0,0,i*45))


def halo(g):
    b,c=g.bone,g.cube
    b('scale_halo',(0,35,18),'root')
    for i in range(24):
        a=tau*i/24
        c('scale_halo',(21*cos(a),35+21*sin(a),18),(2,5,2),B,(0,0,15*i))
        if i%3==0: c('scale_halo',(21*cos(a),35+21*sin(a),17),(3,3,1),F,(0,0,45+15*i))
    c('scale_halo',(0,48,18),(35,2,2),B)
    for s in (-1,1):
        c('scale_halo',(s*17,44,18),(1,8,1),B)
        c('scale_halo',(s*17,40,18),(8,1,3),F)
    for i in range(6):
        k=f'coin_{i}'
        a=tau*i/6
        x,y=25*cos(a),35+22*sin(a)
        b(k,(x,y,15),'scale_halo')
        c(k,(x,y,15),(5,5,2),B,(0,0,45))
        c(k,(x,y,15),(5,5,3),B)
        for s in (-1,1): c(k,(x,y,15+s*1.62),(2,2,1),F,(0,0,45))


def motions():
    idle,walk,maul,guard,heart,snap,bait,sweep,down = clips = [
        anim.Animation(name,length,name in ('idle','walk')) for name,length in (
            ('idle',3),('walk',1.2),('maul_combo',2.1),('seize_guard',7),('heart_open',6.0),
            ('snap_shut',.8),('bait_stagger',2),('counter_sweep',.9),('staggered',5))]
    idle.track('thorax','position',anim.breathe(.72))
    idle.track('crown_head','rotation',lambda t: (-4,6*sin(tau*t),0))
    walk.track('root','position',lambda t: (0,1.4*abs(sin(tau*t)),0),24)
    walk.track('thorax','rotation',lambda t: (-6,8*sin(tau*t),0))
    for s,side,arm in ((-1,'left','maul_arm'),(1,'right','shield_arm')):
        walk.track('leg_'+side,'rotation',lambda t: (s*23*sin(tau*t),0,0),24)
        walk.track(arm,'rotation',lambda t: (10-s*14*sin(tau*t),0,s*7))
        idle.track(arm,'rotation',lambda t: (3+2*sin(tau*t),0,s*5))
        heart.track(arm,'rotation',lambda t: (15,0,s*(10+40*ease(t*6))))
        down.track(arm,'rotation',lambda t: (22,0,s*(5+27*ease(t*8))))
        door='chest_door_'+side
        heart.track(door,'rotation',lambda t: (0,-s*114*ease(t*8),0),48)
        snap.track(door,'rotation',lambda t: (0,-s*114*(1-ease(t*5)),0),32)
    maul.track('maul_arm','rotation',pose((0,0,0,-5),(.18,69,5,-41),(.286,50,-34,-6),
        (.48,141,0,-12),(.57,18,0,-9),(.68,34,0,-17),(1,0,0,-5)),42)
    maul.track('shield_arm','rotation',pose((0,0,0,6),(.5,13,5,34),(.68,20,0,16),
        (.81,70,23,0),(.86,71,52,0),(1,16,0,6)),42)
    maul.track('sovereign_maul','rotation',lambda t: (12*sin(pi*t),0,-11))
    guard.track('shield_arm','rotation',lambda t: (22*ease(7*t),29*ease(7*t),-14*ease(7*t)))
    guard.track('maul_arm','rotation',lambda t: (2,0,-14*ease(t*7)))
    guard.track('back_lock','scale',lambda t: (1+.09*sin(tau*t*12),)*3,84)
    heart.track('gold_heart','scale',lambda t: (1+ease(7*t)*(.15+.15*sin(tau*(6*t+8*t*t))),)*3,120)
    heart.track('gold_heart','position',lambda t: (0,0,-5*ease(8*t)))
    heart.track('crown_head','rotation',lambda t: (15*ease(5*t),0,0))
    snap.track('gold_heart','position',lambda t: (0,0,-5*(1-ease(t*7))))
    snap.track('thorax','rotation',lambda t: (-13*sin(pi*t),0,0))
    bait.track('thorax','rotation',lambda t: (-16*ease(6*t),-8,6))
    bait.track('crown_head','rotation',lambda t: (-21*ease(6*t),6,0))
    bait.track('maul_arm','rotation',lambda t: (0,0,-15))
    sweep.track('maul_arm','rotation',pose((0,20,28,-36),(.23,78,-47,-4),(.48,86,-64,0),(1,10,0,-9)),36)
    sweep.track('shield_arm','rotation',lambda t: (0,0,28))
    sweep.track('thorax','rotation',lambda t: (0,-12*sin(pi*t),0))
    down.track('root','position',lambda t: (0,1.2*sin(pi*ease(t*8))-6.3*ease(t*8-.6),0),48)
    down.track('thorax','rotation',lambda t: (-23*ease(t*8),0,0),48)
    down.track('leg_left','rotation',lambda t: (66*ease(t*8),0,0),48)
    down.track('leg_right','rotation',lambda t: (-62*ease(t*8),0,0),48)
    down.track('sovereign_maul','rotation',lambda t: (24*ease(8*t),0,-15*ease(8*t)),48)
    return clips


def secondary(clip):
    heart = clip.name=='heart_open'
    down = clip.name=='staggered'
    for i in range(4):
        s,front = (1 if i%2 else -1), (1 if i<2 else -1)
        name=f'robe_hem_{i}'
        clip.track(name,'rotation',lambda t: (front*(10+4*sin(tau*t*2+i)),0,s*(9+4*cos(tau*t+i))))
        if down: clip.track(name,'scale',lambda t: (1,1-.32*ease(8*t),1))
    for i in range(6):
        phase=tau*i/6
        def orbit(t):
            angle=phase+tau*(t+2*t*t if heart else t if clip.loop else .17*t*clip.duration)
            contract=1-.65*ease(t) if heart else 1
            depth=6 if clip.name in ('walk','maul_combo','staggered','counter_sweep') else 0
            return (25*(contract*cos(angle)-cos(phase)),22*(contract*sin(angle)-sin(phase)),depth)
        clip.track(f'coin_{i}','position',orbit,90 if heart else 36)
        clip.track(f'coin_{i}','rotation',lambda t: (0,360*t*(5 if heart else 1),0),36)
    if clip.name in ('walk','maul_combo','staggered','counter_sweep'):
        clip.track('scale_halo','position',lambda t: (0,0,5))


def check_motion(geometry, clips):
    check_bounds(geometry, clips, ('coin_', 'scale_halo'))


def build():
    rig = sovereign()
    clips = motions()
    for clip in clips:
        secondary(clip)
    paths = rig.export(ASSETS, compact=True, shell_limit=4)
    motion = anim.export(ASSETS, rig, *clips)
    check_motion(read_json(paths[0])['minecraft:geometry'][0], read_json(motion)['animations'])
    for clip,time in zip(clips, (1.3,.3,.95,2.3,3.74,.14,1.4,.24,1.55), strict=True):
        render(*paths, PREVIEWS/f'{rig.name}_{clip.name}.png', motion,
               f'animation.{rig.name}.{clip.name}', time, cell=440)
    sheet(paths[1:], PREVIEWS/'treasury_boss_atlas.png', 2)


if __name__ == '__main__':
    build()
