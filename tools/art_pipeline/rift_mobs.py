"""Two 64 px atlases. Each forearm carries its own strike arc and weapon pivot."""
from math import pi, sin, tau

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS
from .geo_builder import GeoBuilder
from .preview_renderer import render, sheet

O,E,C,S="obsidian","emerald","cloth","mirror"


def hollow():
    g=GeoBuilder("hollow_stalker",model_space=True)
    g.bone("root",(0,0,0)).bone("thorax",(0,14,0),"root")
    c=g.cube
    c("root",(0,14,0),(6,4,4),C)
    c("thorax",(0,17,.4),(4,8,3),O)
    c("root",(0,15.6,-.1),(6,2,4),S)
    c("thorax",(0,21,-.4),(7,7,5),C,(-12,0,0))
    c("thorax",(0,23,1),(6,5,5),O,(-22,0,0))
    c("thorax",(0,18.7,-2.6),(2,5,1),E)
    c("thorax",(0,19,-3.15),(1,6,1),O)
    c("thorax",(0,23,3.5),(1,6,1),E,(-22,0,0))
    c("thorax",(0,24,-2),(4,5,4),C)
    g.bone("skull",(0,24,-3),"thorax")
    c("skull",(0,26.5,-4),(6,7,5),O,(-8,0,0))
    c("skull",(0,26,-6.3),(4,7,1),C)
    c("skull",(0,27,-7),(2,5,1),E,(0,0,9))
    c("skull",(.3,23.7,-7),(1,2,1),E,(0,0,-14))
    c("skull",(0,26.1,-7.6),(2,1,1),O,(0,0,26))
    c("skull",(-.4,29.9,-6.8),(1,2,1),S,(0,0,14))
    for k in range(4):
        c("thorax",(0,16+2*k,2+.5*k),(2,2,1),S,(0,0,45))
    for sign,side in ((-1,"left"),(1,"right")):
        s=sign
        c("skull",(2.6*s,26,-6.6),(1,6,1),S,(0,0,-16*s))
        c("skull",(2.9*s,29,-4),(1,6,2),O,(20,0,-25*s))
        for k in range(3):
            c("thorax",(s*(1.7+.4*k),18.5+1.8*k,-2.7),(4,1,1),S,(0,0,s*27))
        c("thorax",(s*3.1,23.5,1.9),(2,7,2),O,(40,0,-s*26))
        c("thorax",(s*4.4,26.8,4.3),(1,3,1),E,(40,0,-s*26))
        c("root",(s*2.7,11,2.4),(2,8,1),C,(-14,0,11*s))
        leg="leg_"+side
        g.bone(leg,(s*1.9,14,0),"root")
        c(leg,(s*2.1,11,-.7),(3,6,3),C,(13,0,s*4))
        c(leg,(s*2.5,8.2,-1.2),(3,3,3),O)
        c(leg,(s*2.5,8,-2.7),(2,2,1),S,(0,0,45))
        c(leg,(s*2.6,4.6,.1),(2,7,2),O,(-18,0,0))
        c(leg,(s*2.6,1,.1),(3,2,4),O)
        for dx in (-1,1):
            c(leg,(s*2.6+dx,.55,-2),(1,1,2),S)
        arm,hand="arm_"+side,"claw_"+side
        g.bone(arm,(s*4,22.5,0),"thorax").bone(hand,(s*7,15,1),arm)
        c(arm,(s*5,22.4,0),(4,4,5),O,(0,0,-s*17))
        c(arm,(s*5.8,19,.5),(3,9,3),C,(-9,0,s*16))
        c(arm,(s*5.4,22.5,-2.5),(2,2,1),E,(0,0,45))
        c(hand,(s*7,15,1),(3,3,3),S)
        c(hand,(s*7.6,12,-.5),(3,7,3),O,(25,0,s*7))
        c(hand,(s*8,9,-2.1),(3,3,3),C)
        c(hand,(s*7.6,12,-2.1),(1,6,1),E,(25,0,s*7))
        for j in range(-1,2):
            c(hand,(s*(8+j*1.75),6.4,-3.6),(1,6-abs(j),1),S,(25,0,s*j*10))
            c(hand,(s*(8+j*2.18),3.85+.5*abs(j),-5.1+.18*abs(j)),(1,2,1),E,(54,0,s*j*9))
    return g


def sentinel():
    g=GeoBuilder("mirror_sentinel",model_space=True)
    g.bone("root",(0,0,0)).bone("thorax",(0,13,0),"root")
    c=g.cube
    c("thorax",(0,18,0),(10,11,5),O)
    c("root",(0,12,0),(9,3,5),C)
    c("thorax",(0,18,-3),(6,6,1),S,(0,0,45))
    c("thorax",(0,18,-3.7),(4,4,1),O,(0,0,45))
    c("thorax",(0,18,-4.3),(2,2,1),E,(0,0,45))
    c("thorax",(0,19,2.8),(1,9,1),E)
    c("root",(0,10,-3),(3,7,1),C)
    c("root",(0,12.5,-3.5),(3,3,1),S,(0,0,45))
    g.bone("skull",(0,23,0),"thorax")
    c("skull",(0,26,0),(7,7,6),O)
    c("skull",(0,27,-3.4),(7,1,1),E)
    c("skull",(0,26,-4),(1,6,1),S)
    c("skull",(0,29,.4),(2,4,4),S)
    c("skull",(0,31,1),(1,3,3),E)
    for s,side in ((-1,"left"),(1,"right")):
        c("skull",(s*2,28.3,-3.4),(4,1,1),S,(0,0,14*s))
        c("skull",(s*3.2,25,-3.1),(1,4,1),S,(0,0,-15*s))
        c("thorax",(s*3,21,3),(5,2,1),S,(0,0,s*26))
        c("thorax",(s*2.5,13,3.1),(4,13,1),C,(-9,0,6*s))
        leg,arm="leg_"+side,"arm_"+side
        g.bone(leg,(s*2.4,12,0),"root")
        c(leg,(s*2.6,7,0),(4,10,4),O)
        c(leg,(s*2.6,6,-2.2),(3,3,1),S,(0,0,45))
        c(leg,(s*2.6,1.5,-.6),(4,3,5),O)
        c(leg,(s*2.6,2,-3),(4,1,1),S)
        g.bone(arm,(s*5,22,0),"thorax")
        c(arm,(s*7,18,0),(3,9,3),C)
        c(arm,(s*7,22,0),(5,4,6),O,(0,0,-s*12))
        c(arm,(s*7,21,-3.1),(5,1,1),S,(0,0,-s*12))
        c(arm,(s*9,24,0),(1,5,2),S,(0,0,-s*27))
        c(arm,(s*7.5,14,-1),(4,5,4),O,(20,0,0))
        c(arm,(s*7.5,12,-3.2),(3,3,3),S)
    g.bone("aegis",(-7.5,12,-4),"arm_left")
    c("aegis",(-7,14.5,-5.6),(10,13,2),O)
    c("aegis",(-7,8,-5.7),(7,7,2),O,(0,0,45))
    for s in (-1,1):
        c("aegis",(-7+s*4.6,13,-6.8),(1,12,1),S)
        c("aegis",(-7+s*2.4,5,-6.8),(1,7,1),S,(0,0,-s*45))
        c("aegis",(-7+s*2.4,21,-6.8),(1,7,1),S,(0,0,s*45))
        c("aegis",(-7+s*2.1,14,-6.8),(3,11,1),E,(0,s*15,0))
    c("aegis",(-7,14,-7.7),(6,6,1),S,(0,0,45))
    c("aegis",(-7,14,-8.3),(4,4,1),O,(0,0,45))
    c("aegis",(-7,14,-9),(2,6,1),E)
    g.bone("pole",(7.5,12,-4),"arm_right",(0,0,-8))
    c("pole",(7.5,15,-4),(1,28,1),S)
    c("pole",(7.5,26,-4),(2,7,2),O)
    c("pole",(7.5,32,-4),(2,7,1),E)
    c("pole",(7.5,35,-4),(1,4,1),S)
    c("pole",(9,27,-4.24),(5,2,1),S,(0,0,24))
    c("pole",(11,27,-4),(3,9,1),E,(0,0,-22))
    c("pole",(12.65,26,-4.12),(1,9,1),S,(0,0,-22))
    c("pole",(5.8,25,-4),(1,6,1),E,(0,0,-26))
    c("pole",(7.5,2,-4),(2,2,2),E,(0,0,45))
    return g


def clips(g):
    heavy="pole" in g.bones
    idle=anim.Animation("idle",2.8 if heavy else 2.14).track("thorax","position",anim.breathe(.42))
    idle.track("skull","rotation",lambda t:(3*sin(tau*t),6*sin(tau*t),0))
    walk=anim.Animation("walk",1.1 if heavy else .76).track("thorax","position",lambda t:(0,.48*abs(sin(tau*t)),0))
    for s,side in ((-1,"left"),(1,"right")):
        idle.track("arm_"+side,"rotation",lambda t:(s*3*sin(tau*t),0,0))
        walk.track("leg_"+side,"rotation",lambda t:(s*(19 if heavy else 27)*sin(tau*t),0,0))
        walk.track("arm_"+side,"rotation",lambda t:(-s*(5 if heavy else 16)*sin(tau*t),0,0))
    if not heavy:
        bite=anim.Animation("attack_mimic",.62,False)
        bite.track("thorax","rotation",lambda t:(-13*sin(pi*t),17*sin(tau*t),0))
        for s,side in ((-1,"left"),(1,"right")):
            bite.track("arm_"+side,"rotation",anim.slash(-26,76 if s==1 else 49))
            bite.track("claw_"+side,"rotation",lambda t:(17*sin(pi*t),0,9*s*sin(pi*t)))
        return idle,walk,bite
    bash=anim.Animation("shield_bash",.65,False)
    bash.track("arm_left","rotation",anim.slash(-10,24))
    bash.track("aegis","rotation",lambda t:tuple(-v for v in anim.slash(-10,24)(t)))
    bash.track("thorax","rotation",lambda t:(-7*sin(pi*t),-16*sin(pi*t),0))
    sweep=anim.Animation("halberd_sweep",.86,False)
    sweep.track("arm_right","rotation",lambda t:(28*sin(pi*t),0,18*sin(pi*t)))
    sweep.track("pole","rotation",lambda t:(-103*sin(pi*t)**2,46*sin(tau*t)*sin(pi*t),0))
    sweep.track("thorax","rotation",lambda t:(0,25*sin(tau*t),0))
    return idle,walk,bash,sweep


def build():
    textures=[]
    for g in (hollow(),sentinel()):
        files=g.export(ASSETS,compact=True)
        textures.extend(files[1:])
        actions=clips(g)
        path=anim.export(ASSETS,g,*actions)
        for a in actions:
            t=a.duration*(.25 if a.loop else .5)
            render(*files,PREVIEWS/f"{g.name}_{a.name}.png",path,f"animation.{g.name}.{a.name}",t,cell=332)
    sheet(textures,PREVIEWS/"rift_atlas.png",2)
