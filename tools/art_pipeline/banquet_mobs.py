"""A six-legged honey tank and a split-bellied banquet steward."""
from math import sin, cos, tau, pi
from .common import ASSETS, PREVIEWS, read_json
from .geo_builder import GeoBuilder
from .preview_renderer import render, scene, sheet
from . import anim_builder as anim


def grub():
    g=GeoBuilder('honeycomb_grub',model_space=True,compact=True)
    g.bone('root',(0,0,0)).bone('thorax',(0,4,0),'root').bone('sac',(0,7,1),'thorax')
    g.cube('thorax',(0,6,0),(10,7,16),'chitin')
    for z,y,w in ((-6,9,13),(-1,11,12),(4,10,10),(9,8,8),(13,7,5)):
        g.cube('sac',(0,y,z),(w,w-1,6),'chitin',(8,0,0))
        g.cube('sac',(0,y+w*.4,z),(w-5 if w>7 else 3,6,4),'nectar',(0,0,45))
        for s in (-1,1):
            g.cube('sac',(s*w*.43,y+1,z),(4,6,4),'nectar',(0,0,s*23))
    g.bone('sting',(0,7,13),'thorax')
    g.cube('sting',(0,8,16),(5,5,6),'amethyst',(-25,0,45))
    g.cube('sting',(0,10,20),(2,2,7),'bone',(-31,0,0))
    for k,s in enumerate((-1,1)):
        for i,z in enumerate((-6,0,6)):
            leg=f'leg{k}{i}'
            g.bone(leg,(5*s,6,z),'root')
            g.cube(leg,(s*8,6,z+i-1),(3,9,3),'chitin',((i-1)*17,0,-s*77))
            g.cube(leg,(s*12,4.4,z+2*(i-1)),(3,8,3),'antique',(0,0,s*22))
            g.cube(leg,(s*14,1.5,z+2*(i-1)-1),(2,3,4),'bone')
    g.bone('head',(0,7,-7),'thorax')
    g.cube('head',(0,8,-11),(13,9,8),'chitin',(12,0,0))
    g.cube('head',(0,7,-15),(6,6,5),'lacquer',(0,0,45))
    g.cube('head',(0,7,-17),(4,4,3),'nectar',(0,0,45))
    for s in (-1,1):
        g.cube('head',(s*5,10,-15),(4,4,3),'sunfire',(0,0,s*29))
        g.cube('head',(s*6,5,-16),(3,3,8),'bone',(15,-s*15,0))
        g.cube('head',(s*5,5,-21),(2,2,5),'bone',(-20,s*42,0))
        g.cube('head',(s*7,15,-14),(2,11,2),'antique',(-33,0,-s*36))
        g.cube('head',(s*10,19,-18),(3,4,3),'nectar',(0,0,45))
    return g


def attendant():
    g=GeoBuilder('maw_attendant',model_space=True,compact=True)
    g.bone('root',(0,0,0)).bone('thorax',(0,15,0),'root')
    g.cube('thorax',(0,19,1),(8,11,7),'chitin')
    g.cube('thorax',(0,26,0),(13,12,9),'chitin',(-12,0,0))
    g.cube('thorax',(0,31,-1),(17,6,8),'antique')
    g.cube('thorax',(0,24,-4),(9,16,6),'sinew')
    g.cube('thorax',(0,24,-6),(6,15,4),'lacquer')
    for y in (18,22,26,30):
        g.cube('thorax',(0,y,5),(3,4,3),'antique',(0,0,45))
    g.bone('throat',(0,24,-8),'thorax')
    for y,w in ((20,2),(24,4),(28,2)):
        g.cube('throat',(0,y,-8),(w,5,3),'sunfire' if w==4 else 'nectar',(0,0,45))
    g.cube('thorax',(0,33,-3),(6,8,6),'chitin',(-41,0,0))
    g.bone('head',(0,34,-5),'thorax').cube('head',(0,36,-7),(8,8,8),'chitin',(12,0,0))
    g.cube('head',(0,37,-11),(9,4,3),'bone')
    g.cube('head',(0,35,-12),(6,2,2),'nectar')
    for i,s in enumerate((-1,1)):
        jaw,arm,fore,leg=[n+str(i) for n in ('jaw','arm','fore','leg')]
        g.bone(jaw,(s*6,25,-4),'thorax')
        g.cube(jaw,(s*6,24,-6),(4,16,5),'chitin',(0,0,-s*9))
        for j,y in enumerate((18,21.5,25,28.5,31)):
            x=5.4+.4*j
            g.cube(jaw,(s*x,y,-9),(3,3,6),'antique',(0,-s*21,0))
            g.cube(jaw,(s*(x-1),y,-12),(6 if j in (1,3) else 5,2,2),'bone',(0,-s*29,s*(j-2)*13))
        g.bone(arm,(s*8,31,0),'thorax')
        g.cube(arm,(s*11,26,2),(4,15,5),'chitin',(-18,0,s*26))
        g.cube(arm,(s*10,32,0),(6,6,6),'antique',(0,0,45))
        g.bone(fore,(s*14,20,4),arm)
        g.cube(fore,(s*15,15,0),(4,15,4),'antique',(38,0,s*10))
        g.cube(fore,(s*16,10,-5),(5,6,5),'chitin',(34,0,0))
        for j in (-1,0,1):
            g.cube(fore,(s*16+j*2,6,-9),(2,10-abs(j)*2,2),'bone',(36,0,j*10))
        g.bone(leg,(s*3,16,0),'root')
        g.cube(leg,(s*4,12,-1),(5,10,5),'chitin',(18,0,s*12))
        g.cube(leg,(s*5,6,0),(4,10,4),'antique',(-28,0,0))
        g.cube(leg,(s*5,2,0),(5,4,8),'chitin')
        g.cube(leg,(s*5,9,-4),(3,4,3),'nectar',(0,0,45))
        g.cube('head',(s*4,40,-6),(2,8,3),'antique',(22,0,-s*18))
    return g


def clips(larva):
    idle=anim.Animation('idle',2)
    walk=anim.Animation('crawl' if larva else 'prowl',.88)
    attack=anim.Animation('acid_spit' if larva else 'gorge',.8,False)
    weak=anim.Animation('honey_burst' if larva else 'choke',.68 if larva else 2,False)
    idle.track('thorax','position',anim.breathe(.45))
    walk.track('thorax','position',anim.breathe(.38))
    def snap(t):
        return sin(pi*min(1,max(0,(t-.12)/.78)))**2
    for i,s in enumerate((-1,1)):
        if larva:
            for k in range(3):
                phase = s*(-1)**k
                walk.track(f'leg{i}{k}','position',lambda t:(0,1.8*max(0,phase*sin(tau*t)),2*phase*cos(tau*t)))
        else:
            arm,leg,fore,jaw=[n+str(i) for n in ('arm','leg','fore','jaw')]
            walk.track(arm,'rotation',lambda t:(-9*s*sin(tau*t),0,0))
            walk.track(leg,'position',lambda t:(0,2*max(0,s*sin(tau*t)),s*3*cos(tau*t)))
            for clip,amount in ((idle,3),(walk,6),(attack,36),(weak,16)):
                clip.track(jaw,'rotation',lambda t:(0,-s*amount*snap(t),0))
                clip.track(jaw,'position',lambda t:(s*amount*.06*snap(t),0,0))
            attack.track(arm,'rotation',lambda t:(55*snap(t),-s*8*snap(t),s*6*snap(t)))
            attack.track(fore,'rotation',lambda t:(26*snap(t),s*20*snap(t),0))
            idle.track(fore,'rotation',lambda t:(5*sin(tau*t),0,0))
            weak.track(arm,'rotation',lambda t:(47*min(1,t*6,(1-t)*6),0,0))
            weak.track(fore,'rotation',lambda t:(16*sin(pi*t),0,0))
    if larva:
        for clip,amp in ((idle,.05),(walk,.08),(attack,.18),(weak,.27)):
            clip.track('sac','scale',lambda t:(1+amp*snap(t),1+amp*snap(t),1))
            clip.track('sting','rotation',lambda t:(-amp*100*snap(t),7*sin(tau*t),0))
        attack.track('head','rotation',lambda t:(24*snap(t),0,0))
        attack.track('head','position',lambda t:(0,0,-2*snap(t)))
        weak.track('thorax','rotation',lambda t:(0,0,8*sin(pi*t)*sin(tau*t*4)))
    else:
        attack.track('thorax','rotation',lambda t:(6*sin(tau*t)-23*snap(t),0,0))
        attack.track('head','rotation',lambda t:(31*snap(t),0,0))
        attack.track('throat','scale',lambda t:(1+.65*snap(t),1,1+.4*snap(t)))
        attack.track('throat','position',lambda t:(0,0,-3*snap(t)))
        weak.track('thorax','rotation',lambda t:(-30*min(1,t*6,(1-t)*6),0,0))
        weak.track('head','rotation',lambda t:(-12,10*sin(6*tau*t),0))
    return idle,walk,attack,weak


def check_ground(geometry, clips):
    for name, clip in clips.items():
        for tick in range(round(clip['animation_length']*20)+1):
            floor = min(quad[:,1].min() for quad,_ in scene(geometry,clip,tick/20))
            if abs(floor) > .05:
                raise ValueError(f'{name} tick {tick}: ground contact {floor:.2f}')


def build():
    textures=[]
    for g in (grub(),attendant()):
        files=g.export(ASSETS,seed=657,shell_limit=5)
        textures.extend(files[1:])
        actions=clips('sac' in g.bones)
        path=anim.export(ASSETS,g,*actions)
        check_ground(read_json(files[0])['minecraft:geometry'][0],read_json(path)['animations'])
        for action in actions:
            render(*files,PREVIEWS/f'{g.name}_{action.name}.png',path,f'animation.{g.name}.{action.name}',
                   action.duration*(.25 if action.loop else .5),cell=314)
    sheet(textures,PREVIEWS/'banquet_atlas.png',2)
