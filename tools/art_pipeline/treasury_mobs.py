"""Treasury attendants: animated weighing lantern, hook, vault door and execution maul."""
from math import sin, pi, tau
from . import anim_builder as anim
from .common import ASSETS, PREVIEWS
from .geo_builder import GeoBuilder
from .preview_renderer import render, sheet

O, B, F, W, R = 'blackgold', 'brass', 'sunfire', 'wax', 'ruby'


def body(name, heavy):
    g=GeoBuilder(name,model_space=True)
    g.bone('root',(0,0,0)).bone('chest',(0,12,0),'root')
    c=g.cube
    width=11 if heavy else 7
    c('chest',(0,18,0),(width,12,6 if heavy else 4),O)
    c('root',(0,12,0),(width,3,6 if heavy else 4),O)
    c('root',(0,12.5,0),(width+1,1,7 if heavy else 5),B)
    c('root',(0,12.5,-3.6 if heavy else -2.6),(3,3,1),B,(0,0,45))
    c('root',(0,12.5,-4.1 if heavy else -3.1),(1,1,1),R)
    for side,s in (('left',-1),('right',1)):
        u=2.7 if heavy else 1.8
        leg='leg_'+side
        g.bone(leg,(s*u,12,0),'root')
        n=4 if heavy else 3
        c(leg,(s*u,7,0),(n,11,n),O)
        c(leg,(s*u,1.5,-.6),(n+1,3,n+1),O)
        c(leg,(s*u,2,-n/2-.95),(n,1,1),B)
        c(leg,(s*u,7,-n/2),(n-1,n-1,1),B,(0,0,45))
        x=8 if heavy else 5.3
        arm='arm_'+side
        g.bone(arm,(s*width/2,22,0),'chest')
        c(arm,(s*x,18,0),(n,9,n),O)
        c(arm,(s*x,22,0),(n+2,4,n+2),O if heavy else W,(0,0,-13*s))
        c(arm,(s*x,22,-n/2-1),(n+2,1,1),B,(0,0,-13*s))
        c(arm,(s*(x+.16),14.4,-1),(n,5,n),B if heavy else O,(25,0,0))
        c(arm,(s*x,12.8,-2.7),(n,3,n),O)
        c(arm,(s*(x-.1),14,-3.15),(n,1,n),B)
    return g


def taxman():
    g=body('gilded_taxman',False)
    c=g.cube
    # Stooped collar, split tails and flared top hat.
    c('chest',(0,22,1),(8,6,5),W,(-18,0,0))
    c('chest',(0,22,-1.7),(8,3,4),W)
    for s in (-1,1):
        c('chest',(s*2,15,3.3),(4,16,1),W,(-10,0,s*7))
        c('chest',(s*2.85,9,4.55),(4,1,1),B,(-10,0,s*7))
        c('chest',(s*2,17,-2.3),(1,8,1),B,(0,0,-s*10))
        c('chest',(s*2,22,-3.8),(4,1,1),B,(0,0,s*22))
    c('chest',(0,19,-3.3),(3,3,1),W,(0,0,45))
    c('chest',(0,19,-4),(2,2,1),R,(0,0,45))
    g.bone('head',(0,23,-2),'chest')
    c('head',(0,25,-2.4),(6,6,5),O)
    c('head',(0,24,-5.1),(1,4,1),B,(15,0,0))
    for s in (-1,1):
        c('head',(s*1.65,25.3,-5),(2,1,1),F,(0,0,s*12))
        c('head',(s*2.7,23.5,-4.6),(1,3,1),B)
    c('head',(0,28,-2.5),(11,1,9),O)
    c('head',(0,27.8,-7),(11,1,1),B)
    c('head',(0,31,-2.5),(6,6,5),O)
    c('head',(0,29.3,-2.5),(7,1,6),W)
    c('head',(0,33.5,-2.5),(7,2,6),O)
    c('head',(0,34.4,-5.5),(7,1,1),B)
    c('head',(-2,29.6,-5.8),(2,2,1),R,(0,0,45))
    g.bone('lantern',(-5.3,13,-4),'arm_left')
    c('lantern',(-5.3,11,-4),(1,5,1),B)
    c('lantern',(-5.3,9,-4),(7,1,3),B)
    c('lantern',(-5.3,6.6,-4),(3,4,2),F)
    for s in (-1,1):
        c('lantern',(-5.3+s*2,6.6,-4),(1,4,3),O)
        c('lantern',(-5.3+s*2.9,8.5,-4),(1,2,1),R)
    c('lantern',(-5.3,6.5,-5.3),(1,4,1),B)
    c('lantern',(-5.3,4.5,-4),(5,1,4),B)
    c('lantern',(-5.3,3.5,-4),(2,2,2),O,(0,0,45))
    g.bone('hook',(5.3,13,-4),'arm_right')
    c('hook',(5.3,13,-5),(1,1,5),B)
    c('hook',(5.3,10,-7),(2,7,2),B,(0,0,8))
    c('hook',(7.5,6.8,-7),(4,2,2),B,(0,0,8))
    c('hook',(9.1,8.4,-7),(1,4,1),F,(0,0,-9))
    return g


def warden():
    g=body('vault_warden',True)
    c=g.cube
    g.bone('head',(0,23,0),'chest')
    c('head',(0,26,0),(8,7,7),O)
    c('head',(0,26,-3.6),(7,1,1),R)
    c('head',(0,26,-4.1),(1,6,1),B)
    c('head',(0,30,0),(3,3,4),B)
    c('chest',(0,18.3,-3),(7,7,1),B,(0,0,45))
    c('chest',(0,18.3,-3.6),(5,5,1),O,(0,0,45))
    c('chest',(0,18.3,-4.2),(3,3,1),R,(0,0,45))
    c('chest',(0,18.3,3.3),(5,5,1),B,(0,0,45))
    c('chest',(0,18.3,3.9),(3,3,1),R,(0,0,45))
    c('root',(0,9,-3),(4,6,1),W)
    for s in (-1,1):
        c('head',(s*2.3,27.5,-3.6),(5,1,1),B,(0,0,s*12))
        c('head',(s*3.5,28,0),(2,6,3),B,(0,0,-s*15))
        c('chest',(s*4.4,22,0),(3,5,7),O)
        c('chest',(s*3,20,3.4),(6,1,1),B,(0,0,s*35))
    g.bone('door',(-8,13,-4),'arm_left')
    c('door',(-8,14,-6),(11,16,3),O)
    for s in (-1,1):
        c('door',(-8+s*5,14,-7.7),(1,15,1),B)
        c('door',(-8,14+s*7,-7.7),(10,1,1),B)
        for k in (-1,1): c('door',(-8+4*s,14+5*k,-8),(2,2,1),B)
    c('door',(-8,14,-8),(8,8,1),B,(0,0,45))
    c('door',(-8,14,-8.6),(6,6,1),W,(0,0,45))
    c('door',(-8,15,-9.2),(3,3,1),R,(0,0,45))
    c('door',(-8,12.5,-9.2),(1,3,1),F)
    g.bone('maul',(8,13,-5),'arm_right',(0,0,-17))
    c('maul',(8,16,-5),(2,23,2),B)
    c('maul',(8,5,-5),(3,3,3),O)
    c('maul',(8,25,-5),(11,6,5),O)
    for s in (-1,1):
        c('maul',(8+5*s,25,-5),(2,7,6),B)
        c('maul',(8+5*s,21.5,-5),(3,1,5),F)
    c('maul',(8,25,-7.6),(4,4,1),B,(0,0,45))
    c('maul',(8,25,-8.2),(2,2,1),R,(0,0,45))
    return g


def clips(g):
    heavy='maul' in g.bones
    idle=anim.Animation('idle',2.85 if heavy else 2.4).track('chest','position',anim.breathe(.4))
    idle.track('head','rotation',lambda t:(3*sin(tau*t),7*sin(tau*t),0))
    walk=anim.Animation('walk',1.14 if heavy else .84).track('chest','position',lambda t:(0,.5*abs(sin(tau*t)),0))
    for side,s in (('left',-1),('right',1)):
        idle.track('arm_'+side,'rotation',lambda t,s=s:(s*3*sin(tau*t),0,0))
        walk.track('leg_'+side,'rotation',lambda t,s=s:(s*(18 if heavy else 25)*sin(tau*t),0,0))
        walk.track('arm_'+side,'rotation',lambda t,s=s:(-s*(6 if heavy else 12)*sin(tau*t),0,0))
    if not heavy:
        walk.track('lantern','rotation',lambda t:(8*sin(tau*t),0,6*sin(tau*t)))
        cast=anim.Animation('tax_cast',.92,False)
        cast.track('chest','rotation',lambda t:(-8*sin(tau*t),-12*sin(pi*t),0))
        cast.track('arm_left','rotation',lambda t:(84*sin(pi*t),0,-12*sin(pi*t)))
        cast.track('lantern','rotation',lambda t:(-70*sin(pi*t),0,7*sin(pi*t)))
        swipe=anim.Animation('hook_swipe',.62,False)
        swipe.track('chest','rotation',lambda t:(-8*sin(pi*t),32*sin(tau*t),0))
        swipe.track('arm_right','rotation',lambda t:(63*sin(pi*t),40*sin(tau*t)*sin(pi*t),14*sin(pi*t)))
        swipe.track('hook','rotation',lambda t:(-24*sin(pi*t),15*sin(tau*t),0))
        return idle,walk,cast,swipe
    slam=anim.Animation('vault_slam',1.05,False)
    slam.track('arm_right','rotation',lambda t:(26*sin(pi*t),0,18*sin(pi*t)))
    slam.track('maul','rotation',lambda t:(-181*sin(pi*t)**3,0,0))
    slam.track('chest','rotation',lambda t:(-14*sin(pi*t),-14*sin(tau*t),0))
    bash=anim.Animation('shield_lock',.78,False)
    bash.track('chest','rotation',lambda t:(-9*sin(pi*t),-18*sin(pi*t),0))
    bash.track('arm_left','rotation',lambda t:(37*sin(pi*t),0,14*sin(pi*t)))
    bash.track('door','rotation',lambda t:(-32*sin(pi*t),12*sin(pi*t),-13*sin(pi*t)))
    return idle,walk,slam,bash


def build():
    textures=[]
    for g in (taxman(),warden()):
        files=g.export(ASSETS,compact=True,shell_limit=5 if "maul" in g.bones else 2)
        textures.extend(files[1:])
        actions=clips(g)
        path=anim.export(ASSETS,g,*actions)
        for a in actions:
            render(*files,PREVIEWS/f'{g.name}_{a.name}.png',path,f'animation.{g.name}.{a.name}',
                   a.duration*(.25 if a.loop else .5),cell=316)
    sheet(textures,PREVIEWS/'treasury_atlas.png',2)
