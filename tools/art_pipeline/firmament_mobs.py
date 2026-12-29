"""White stone guardians: shared sculpted ivory and antique gilt ramps."""
from math import sin, cos, tau
from PIL import Image, ImageColor
from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, save_png
from .geo_builder import GeoBuilder, MATERIALS
from .preview_renderer import render, sheet

STONE, GOLD, DARK, LIGHT = 'mirror', 'antique', 'lacquer', 'rime'
RAMPS = {STONE: ('#495764','#8396AC','#B1C2D3','#DBE6F0','#EFF6FB','#FFFFFF'),
         DARK: ('#080611','#110D1C','#1E142D','#291933','#381654','#544076'),
         LIGHT: ('#381654','#764CC3','#A071E4','#D8C8FF','#F2D6FF','#F8FEFF')}
SIDES = (('left',-1),('right',1))


def guard():
    g = GeoBuilder('faceless_praetorian', model_space=True, compact=True)
    c = g.cube
    g.bone('root',(0,16,0)).bone('torso',(0,17,0),'root').bone('helm',(0,32,0),'torso')
    c('root',(0,17,0),(10,5,6),DARK)
    c('torso',(0,24,0),(11,13,6),STONE)
    c('torso',(0,29,0),(14,5,7),GOLD)
    c('torso',(0,27,-4),(7,7,2),STONE,(0,0,45))
    c('torso',(0,27,-5),(3,3,1),LIGHT,(0,0,45))
    c('torso',(0,19,0),(12,2,7),GOLD)
    c('helm',(0,36,0),(8,10,7),STONE)
    c('helm',(0,36,-3.6),(6,8,1),DARK)
    c('helm',(0,40,0),(9,2,8),GOLD)
    c('helm',(0,39,-4.4),(2,2,1),LIGHT,(0,0,45))
    for side,s in SIDES:
        arm,leg='arm_'+side,'leg_'+side
        g.bone(arm,(8*s,29,0),'torso').bone(leg,(3*s,16,0),'root')
        c('helm',(s*4,42,0),(1,7,2),GOLD,(0,0,12*s))
        c(arm,(s*8,23,0),(4,14,4),DARK)
        c(arm,(s*9,29,0),(7,6,8),STONE,(0,0,s*12))
        c(arm,(s*9,26,0),(7,1,8),GOLD,(0,0,s*12))
        c(arm,(s*8,20,0),(5,5,5),STONE)
        c(arm,(s*8,17,0),(5,1,5),GOLD)
        c(leg,(s*3,8,0),(5,16,5),STONE)
        c(leg,(s*3,7,-2),(4,4,2),GOLD,(0,0,45))
        c(leg,(s*3,2,-1),(5,4,7),DARK)
        c('root',(s*4,14,0),(5,9,8),STONE,(0,0,-s*13))
    c('arm_right',(10,17,-1),(5,3,4),DARK)
    g.bone('halberd',(11,17,-2),'arm_right')
    c('halberd',(12,24,-2),(2,45,2),GOLD)
    c('halberd',(12,46,-2),(2,11,2),STONE)
    c('halberd',(15,41,-2),(6,9,2),STONE,(0,0,27))
    c('halberd',(9,41,-2),(4,4,2),GOLD,(0,0,45))
    c('halberd',(12,41,-3),(3,3,1),LIGHT,(0,0,45))
    return g


def cantor():
    g=GeoBuilder('crown_cantor',model_space=True,compact=True)
    c=g.cube
    g.bone('root',(0,17,0)).bone('crown',(0,22,0),'root')
    c('root',(0,17,0),(7,13,7),DARK)
    c('root',(0,17,-4),(5,5,2),GOLD,(0,0,45))
    c('root',(0,17,-5),(3,3,1),LIGHT,(0,0,45))
    c('root',(0,25,0),(6,6,6),LIGHT,(0,0,45))
    for i in range(8):
        a=tau*i/8
        x,z=8*sin(a),-8*cos(a)
        c('crown',(x,25,z),(7,3,2),GOLD,(0,-45*i,0))
        c('crown',(x,21-i%2,z),(3,8+2*(i%2),2),STONE,(0,-45*i,0))
        c('crown',(x,17-2*(i%2),z),(1,4,1),LIGHT)
        c('root',(.59*x,10,.59*z),(4,11,2),STONE if i%2 else GOLD,(18,-45*i,0))
    for side,s in SIDES:
        wing='wing_'+side
        g.bone(wing,(5*s,18,0),'root')
        for i in range(4):
            c(wing,((9+i*2)*s,16+2*i,2+i),(3,10+2*i,2),STONE,(0,0,(10+10*i)*s))
        c(wing,(11*s,18,1),(2,16,1),GOLD,(0,0,54*s))
    return g


def clips(guard):
    moves = [('charge',1.2),('cleave',.5),('stun',2)] if guard else [('cast',1),('fire',.3)]
    for key,duration in [('idle',2),('walk',1),*moves]:
        clip=anim.Animation(key,duration,key in ('idle','walk'))
        clip.track('root','position',lambda t:(0,(.25 if guard else 1.4)*sin(tau*t),0))
        if guard:
            clip.track('torso','rotation',lambda t:((32 if key=='stun' else 3)+3*sin(tau*t),0,0))
            for side,s in SIDES:
                clip.track('leg_'+side,'rotation',lambda t:(s*(22 if key=='walk' else 2)*cos(tau*t),0,0))
                clip.track('arm_'+side,'rotation',lambda t:(-s*6*cos(tau*t),0,s*6))
            clip.track('halberd','rotation',lambda t:({'charge':-62*t,'cleave':-62+155*min(1,t*3),
                       'stun':45}.get(key,4*sin(tau*t)),0,0))
        else:
            clip.track('crown','rotation',lambda t:(0,90*t if key=='cast' else 12*sin(tau*t),0))
            for side,s in SIDES:
                clip.track('wing_'+side,'rotation',lambda t:(0,0,s*(12*cos(tau*t)+(38*t if key=='cast' else 0))))
        yield clip


def build():
    textures=[]
    for g in (guard(),cantor()):
        files=g.export(ASSETS,seed=885,shell_limit=5)
        _,texture,mask=files
        colors={ImageColor.getrgb(a):ImageColor.getrgb(b) for mat,ramp in RAMPS.items()
                for a,b in zip(MATERIALS[mat],ramp)}
        atlas=Image.open(texture).convert('RGBA')
        atlas.putdata([(*colors.get(p[:3],p[:3]),p[3]) for p in atlas.getdata()])
        bright={ImageColor.getrgb(c) for c in RAMPS[LIGHT][2:]}
        glow=Image.new('RGBA',atlas.size)
        glow.putdata([p if p[:3] in bright else (0,0,0,0) for p in atlas.getdata()])
        save_png(atlas,texture)
        save_png(glow,mask)
        textures.extend(files[1:])
        actions=list(clips(g.name.startswith('faceless')))
        path=anim.export(ASSETS,g,*actions)
        for clip in actions:
            phase={'charge':1,'cleave':.36,'cast':.9}.get(clip.name,.15)
            render(*files,PREVIEWS/f'firmament_{g.name}_{clip.name}.png',path,
                   f'animation.{g.name}.{clip.name}',clip.duration*phase,cell=320)
    sheet(textures,PREVIEWS/'firmament_mob_atlas.png',2)
