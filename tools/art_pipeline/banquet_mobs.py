"""A six-legged honey tank and a split-bellied banquet steward."""
from math import sin, cos, tau, pi
from .common import ASSETS, PREVIEWS
from .geo_builder import GeoBuilder
from .preview_renderer import render, sheet
from . import anim_builder as anim


def grub():
    g=GeoBuilder('honeycomb_grub',model_space=True,compact=True)
    g.bone('root',(0,0,0)).bone('thorax',(0,4,0),'root').bone('sac',(0,7,1),'thorax')
    g.cube('thorax',(0,5,0),(12,7,18),'chitin')
    for i in range(3):
        z=6-i*6
        g.cube('sac',(0,10,z),(14-i,10,7),'antique')
        g.cube('sac',(0,14,z),(7,4,4),'nectar')
        for k,s in enumerate((-1,1)):
            leg=f'leg{k}{i}'
            g.bone(leg,(5*s,6,z),'thorax')
            g.cube(leg,(7*s,4,z),(4,7,4),'chitin',(0,0,s*37))
            g.cube(leg,(9*s,2,z-1),(3,4,5),'bone')
            g.cube('sac',(6*s,10,z),(3,5,4),'nectar',(0,0,-s*20))
    g.bone('head',(0,6,-7),'thorax').cube('head',(0,7,-10),(10,8,7),'chitin')
    g.cube('head',(0,7,-14),(5,5,3),'nectar')
    for s in (-1,1):
        g.cube('head',(s*4,10,-13),(3,2,2),'nectar')
        g.cube('head',(s*4,5,-14),(2,6,2),'bone',(18,0,s*17))
        g.cube('head',(s*4,13,-10),(2,7,2),'antique',(-21,0,-s*34))
    return g


def attendant():
    g=GeoBuilder('maw_attendant',model_space=True,compact=True)
    g.bone('root',(0,0,0)).bone('thorax',(0,11,0),'root')
    g.cube('thorax',(0,17,0),(13,14,9),'chitin')
    g.cube('thorax',(0,20,1),(17,7,9),'antique')
    g.cube('thorax',(0,16,-5),(7,9,3),'nectar')
    g.bone('head',(0,23,0),'thorax').cube('head',(0,27,-1),(8,8,8),'chitin')
    g.cube('head',(0,29,-5),(10,4,3),'bone')
    g.cube('head',(0,27,-6),(7,2,2),'nectar')
    for i,s in enumerate((-1,1)):
        jaw,arm,leg='jaw'+str(i),'arm'+str(i),'leg'+str(i)
        g.bone(jaw,(s*6,17,-3),'thorax').cube(jaw,(s*5,16,-6),(5,12,5),'chitin')
        for y in (12,15,18,21):g.cube(jaw,(s*2.5, y,-8),(3,2,2),'bone',(0,0,s*14))
        g.bone(arm,(s*8,22,0),'thorax').cube(arm,(s*10,17,0),(5,13,6),'chitin',(0,0,s*12))
        g.cube(arm,(s*11,10,-2),(5,8,6),'antique',(22,0,0))
        for z in (-4,-1):g.cube(arm,(s*11,5,z),(2,6,2),'bone',(-24,0,0))
        g.bone(leg,(s*4,11,0),'root').cube(leg,(s*4,6,0),(6,11,6),'chitin')
        g.cube(leg,(s*4,2,-2),(6,4,8),'bone')
        g.cube(leg,(s*4,7,-3),(4,2,2),'nectar')
        g.cube(arm,(s*11,13,-3),(4,2,2),'bone')
        g.cube('head',(s*5,31,-1),(2,7,3),'antique',(0,0,-s*18))
    return g


def clips(larva):
    idle=anim.Animation('idle',2)
    walk=anim.Animation('crawl' if larva else 'prowl',.88)
    attack=anim.Animation('acid_spit' if larva else 'gorge',.8,False)
    weak=anim.Animation('honey_burst' if larva else 'choke',.68 if larva else 2,False)
    idle.track('thorax','position',anim.breathe(.52))
    walk.track('thorax','position',anim.breathe(.42))
    for i,s in enumerate((-1,1)):
        if larva:
            for k in range(3):
                walk.track(f'leg{i}{k}','rotation',lambda t,s=s,k=k:(23*s*sin(tau*t+k*pi),0,6*cos(tau*t+k*pi)))
        else:
            for name,amount in (('arm',-18),('leg',25)):
                walk.track(name+str(i),'rotation',lambda t,s=s,a=amount:(s*a*sin(tau*t),0,0))
            for clip,amount in ((idle,5),(walk,9),(attack,61),(weak,28)):
                clip.track('jaw'+str(i),'rotation',lambda t,s=s,a=amount:(0,-s*a*sin(pi*t)**2,0))
            attack.track('arm'+str(i),'rotation',lambda t,s=s:(-57*sin(pi*t),s*16,0))
    if larva:
        for clip,amp in ((idle,.06),(walk,.08),(attack,.37),(weak,.48)):
            clip.track('sac','scale',lambda t,a=amp:(1+a*sin(pi*t)**2,)*3)
        attack.track('head','rotation',lambda t:(-32*sin(pi*t),0,0))
        weak.track('thorax','rotation',lambda t:(0,0,11*t*sin(tau*t*4)))
    else:
        attack.track('thorax','rotation',lambda t:(32*sin(pi*t),0,0))
        weak.track('root','rotation',lambda t:(-76*min(1,t*6,(1-t)*6),0,0))
        weak.track('root','position',lambda t:(0,5*min(1,t*6,(1-t)*6),0))
        weak.track('head','rotation',lambda t:(15,10*sin(6*tau*t),0))
    return idle,walk,attack,weak


def build():
    textures=[]
    for g in (grub(),attendant()):
        files=g.export(ASSETS,seed=657,shell_limit=5)
        textures.extend(files[1:])
        actions=clips('sac' in g.bones)
        path=anim.export(ASSETS,g,*actions)
        for action in actions:
            render(*files,PREVIEWS/f'{g.name}_{action.name}.png',path,f'animation.{g.name}.{action.name}',
                   action.duration*(.25 if action.loop else .5),cell=314)
    sheet(textures,PREVIEWS/'banquet_atlas.png',2)
