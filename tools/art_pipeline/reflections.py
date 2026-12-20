"""Floating, articulated Rift silhouettes. All three use the production Box-UV baker."""
from math import pi, sin, tau
from . import anim_builder as anim
from .common import ASSETS, PREVIEWS
from .geo_builder import GeoBuilder
from .preview_renderer import render
from .reference import mirror_knight

O, E, C, S = "obsidian", "emerald", "cloth", "mirror"


def stalker():
    rig = GeoBuilder("rift_stalker")
    rig.bone("root", (0,0,0)).bone("mantle", (0,12,0), "root")
    c = rig.cube
    c("mantle", (0,12,0),(8,9,6),O)
    c("mantle", (0,8,0),(5,4,4),C)
    c("mantle", (0,6,0),(3,4,3),E)
    c("mantle", (0,12,3),(5,5,1),S,(0,0,45))
    c("mantle", (0,12,4),(3,3,1),E,(0,0,45))
    c("mantle", (0,14,-3),(7,7,2),S,(0,0,45))
    c("mantle", (0,14,-4.3),(6,6,1),O,(0,0,45))
    c("mantle", (0,14,-5),(4,4,1),E,(0,0,45))
    c("mantle", (0,14,-5.7),(1,4,1),O)
    c("mantle", (0,15,-6.2),(1,1,1),E)
    c("mantle", (0,9,-3),(3,1,1),E)
    for s,side in [(-1,"left"),(1,"right")]:
        c("mantle",(s*4,17,0),(2,7,3),S,(0,0,-s*31))
        c("mantle",(s*6,20,0),(1,5,2),E,(0,0,-s*15))
        c("mantle",(s*2,8,2),(2,9,1),C,(-16,0,s*16))
        arm = "arm_"+side
        rig.bone(arm,(s*4,13,0),"mantle")
        c(arm,(s*6,12,0),(4,4,4),O,(0,0,45))
        c(arm,(s*7,9,-1),(2,6,3),S,(12,0,s*16))
        c(arm,(s*7.5,5,-2),(2,6,2),E,(20,0,-s*18))
        c(arm,(s*9,7,-2),(1,6,1),E,(28,0,s*9))
    return rig


def phantom():
    rig = GeoBuilder("shadow_mirror")
    rig.bone("root",(0,0,0)).bone("mantle",(0,14,0),"root")
    c = rig.cube
    c("mantle",(0,17,0),(7,10,4),C)
    c("mantle",(0,20,0),(9,3,5),O)
    c("mantle",(0,13,0),(8,2,5),S)
    c("mantle",(0,17,-2.4),(4,4,1),S,(0,0,45))
    c("mantle",(0,17,-3),(2,2,1),E,(0,0,45))
    c("mantle",(0,17,2.5),(1,9,1),E)
    rig.bone("head",(0,21,0),"mantle")
    c("head",(0,25,0),(7,8,7),O)
    c("head",(0,25,-3.6),(5,5,1),S,(0,0,45))
    c("head",(0,25,-4.2),(6,2,1),C)
    c("head",(0,26,3.6),(3,3,1),E,(0,0,45))
    c("head",(0,26,4.2),(1,2,1),O)
    for s,side in [(-1,"left"),(1,"right")]:
        c("head",(s*1.5,25,-4.8),(2,1,1),E,(0,0,12*s))
        c("head",(s*3,28,0),(1,5,4),E,(0,0,-s*22))
        c("mantle",(s*2,8,0),(3,10,3),O,(0,0,s*6))
        c("mantle",(s*3,3,-.5),(3,2,4),E)
        c("mantle",(s*3,10,2.5),(3,13,1),C,(-13,0,s*12))
        c("mantle",(s*3,18,2.6),(1,6,1),E,(0,0,-s*27))
        c("mantle",(s*4,11,3.2),(1,11,1),E,(-13,0,s*12))
        arm = "arm_"+side
        rig.bone(arm,(s*5,21,0),"mantle")
        c(arm,(s*5.3,16,0),(3,10,3),O,(0,0,s*5))
        c(arm,(s*5.3,21,0),(4,3,5),S,(0,0,s*12))
        c(arm,(s*6,14,0),(1,6,4),E)
        c(arm,(s*6,11,0),(3,2,3),S)
        c(arm,(s*6,10,-3),(1,6,2),O,(90,0,0))
        c(arm,(s*6,11,-8),(1,8 if s>0 else 5,2),E,(105,0,0))
    return rig


def sovereign():
    # The sentinel rig is the basis of a larger, winged and crowned encounter form.
    rig, *_ = mirror_knight()
    rig.name = "envy_sovereign"
    c = rig.cube
    rig.bone("halo",(0,25,7),"mantle")
    for s,side in [(-1,"left"),(1,"right")]:
        c("halo",(s*7,33,7),(2,16,2),S,(0,0,s*54))
        c("halo",(s*12,23,7),(2,14,2),O,(0,0,-s*12))
        c("halo",(s*13,28,7),(3,3,3),E,(0,0,45))
        wing = "wing_"+side
        rig.bone(wing,(s*6,20,3),"mantle")
        c(wing,(s*10,17,5),(10,4,3),O,(0,0,-s*35))
        c(wing,(s*13,18,5),(3,15,3),S,(0,0,-s*15))
        c(wing,(s*13,18,7),(2,10,1),E,(0,0,-s*15))
        for i in range(4):
            x = s*(15+2*i)
            c(wing,(x,12+5*i,5),(3,15,2),O,(0,0,-s*(38+4*i)))
            c(wing,(x+s*2,14+5*i,4),(2,10,1),S,(0,0,-s*(38+4*i)))
            c(wing,(x+s*5,16+5*i,3),(1,6,1),E,(0,0,-s*(38+4*i)))
        c("arm_"+side,(s*7,10,-4),(2,2,12),O)
        c("arm_"+side,(s*7,10,-8),(2,8,2),S)
        c("arm_"+side,(s*7,11,-15),(2,4,13),E,(10,0,0))
        c("arm_"+side,(s*7,11,-18),(1,2,13),S,(14,0,0))
    c("halo",(0,38,7),(4,4,2),E,(0,0,45))
    c("head",(0,32,0),(2,7,2),S)
    c("head",(0,35,0),(2,2,2),E,(0,0,45))
    return rig


def build():
    for rig in (phantom(), stalker(), sovereign()):
        idle = anim.Animation("idle",2.4).track("mantle","position",anim.breathe(.85))
        strike = anim.Animation("slash",.56,False).track("arm_right","rotation",anim.slash(-33,74))
        strike.track("arm_left","rotation",anim.slash(-28,16))
        for side,phase in (("left",pi),("right",0)):
            if "halo" in rig.bones:
                for clip in (idle,strike):
                    clip.track("wisp_"+side,"position",anim.orbit(14,phase,2))
                idle.track("wing_"+side,"rotation",lambda t: (0,8*sin(tau*t+phase),0))
            idle.track("arm_"+side,"rotation",lambda t: (5*sin(tau*t+phase),0,0))
        files = rig.export(ASSETS)
        clips = anim.export(ASSETS,rig,idle,strike)
        for key,t in (("idle",.3),("slash",.28)):
            render(*files,PREVIEWS/f"{rig.name}_{key}.png",clips,f"animation.{rig.name}.{key}",t,cell=264)
