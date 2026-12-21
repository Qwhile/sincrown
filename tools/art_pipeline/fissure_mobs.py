"""Charred hooks, living bellows and an eyeless radial feeding disc. One texel atlas per beast."""
from math import sin, cos, pi, tau, atan2, degrees, hypot
from . import anim_builder as anim
from .geo_builder import GeoBuilder
from .common import ASSETS, PREVIEWS
from .preview_renderer import render, sheet

COAL, RAW, IVORY, SAC, FIRE = 'coke','sinew','bone','boil','ember'


def strut(g, bone, a, b, width, material):
    """Meet at a shared joint. Angle each link along its own anatomical plane."""
    x,y,z = (q-p for p,q in zip(a,b))
    assert not x or not z
    r = (degrees(atan2(z,y)),0,0) if not x else (0,0,-degrees(atan2(x,y)))
    g.cube(bone,tuple((p+q)/2 for p,q in zip(a,b)),(width,round(hypot(x,y,z)) + 1,width),material,r)


def leech():
    g=GeoBuilder('blister_leech',model_space=True,compact=True)
    g.bone('root',(0,0,0)).bone('mantle',(0,4,0),'root').bone('boil',(0,6,1),'mantle')
    c=g.cube
    c('mantle',(0,4,0),(12,6,18),RAW)
    c('mantle',(0,4,8),(10,5,7),COAL)
    g.bone('tail',(0,4,10),'mantle')
    c('tail',(0,3,12),(7,4,6),RAW)
    c('tail',(0,2,15),(4,3,4),COAL)
    c('boil',(0,11,1),(11,11,10),SAC)
    c('boil',(-.4,11,.7),(9,8,14),SAC)
    c('boil',(0,11,1),(13,7,8),SAC)
    c('boil',(-1,16,1),(8,4,7),SAC,(0,0,9))
    c('boil',(1,18,0),(3,2,4),RAW)
    for x,y,z in ((-3,14,-5),(3,10,-6),(-5,12,5),(5,14,4),(1,15,6)):
        c('boil',(x,y,z),(3,3,3),RAW,(16,0,23))
        c('boil',(x,y+1,z),(2,2,2),FIRE)
    for i,s in enumerate((-1,1)):
        cage=f'cage{i}'
        g.bone(cage,(s*5,5,1),'mantle')
        for k,z in enumerate((-4,1,6)):
            h=(14,17,15)[k]+i
            strut(g,cage,(s*5,5,z),(s*8,h-3,z),2,COAL)
            strut(g,cage,(s*8,h-3,z),(s*10,h,z),1,IVORY)
            leg=f'leg{i}{k}'
            root=(s*5,4,z-1)
            g.bone(leg,root,'mantle')
            bend=(s*(10+k%2),6+(i+k)%2,z-1)
            strut(g,leg,root,bend,2,COAL)
            strut(g,leg,bend,(s*(12+(i+k)%3),1,z-1),2,COAL)
            c(leg,(s*(12+(i+k)%3),.9,z-2),(1,1,3),IVORY)
    c('mantle',(0,5,-9),(9,8,4),COAL)
    c('mantle',(0,5,-11),(5,5,1),RAW)
    c('mantle',(0,5,-11.6),(3,3,1),COAL)
    for i,(x,y) in enumerate(((1,0),(0,1),(-1,0),(0,-1))):
        petal='lip'+str(i)
        g.bone(petal,(x*3,5+y*3,-10),'mantle')
        c(petal,(x*4,5+y*4,-12),(2,5,5) if x else (5,2,5),RAW,(y*22,-x*22,0))
        for j in (-1,0,1):
            c(petal,(3*x+j*y,5+3*y+j*x,-14-.4*(j==0)),(2,1,1) if x else (1,2,1),IVORY,(y*24,-x*24,0))
    return g


def maw():
    g=GeoBuilder('maw_stalker',model_space=True,compact=True)
    g.bone('root',(0,0,0)).bone('thorax',(0,9,3),'root').bone('rump',(0,9,4),'root')
    c=g.cube
    c('thorax',(0,11,-1),(10,10,13),RAW,(12,0,0))
    c('rump',(0,8,8),(7,6,10),COAL)
    for k in range(6):
        c('thorax',(0,17-k*1.1,-4+k*2.7),(2,6-k//2,2),COAL,(36,0,0))
    g.bone('neck',(0,11,-6),'thorax')
    c('neck',(0,9,-9),(8,7,7),COAL,(-18,0,0))
    c('neck',(0,8,-12.5),(4,5,3),FIRE)
    g.bone('tongue',(0,7,-13),'neck')
    c('tongue',(0,6,-16),(2,1,7),SAC,(-16,0,0))
    c('tongue',(0,4,-20),(1,1,3),FIRE,(-38,0,0))
    for i,s in enumerate((-1,1)):
        jaw=f'jaw{i}'
        g.bone(jaw,(s*3,9,-10),'neck')
        c(jaw,(s*4,9,-15),(4,7,10),COAL,(8,-s*10,0))
        c(jaw,(s*3,8.5,-16),(2,5,8),RAW,(8,-s*10,0))
        c(jaw,(s*4.6,11.8,-16),(3,2,9),IVORY,(9,-s*10,0))
        for k in range(4):
            for b in (-1,1):
                c(jaw,(s*(1.9+.3*k),8.6+2*b-.27*k,-14-k*1.9),(2,1,1),IVORY,(0,0,s*b*22))
        rib=f'rib{i}'
        g.bone(rib,(s*4,14,0),'thorax')
        for k in range(4):
            z=k*2.3-3
            c(rib,(s*5.2,11-.43*k,z),(1,6,1),FIRE,(27,0,0))
            c(rib,(s*5.6,11.4-.43*k,z+.8),(1,8,1),COAL,(27,0,0))
        arm,hook=f'arm{i}',f'hook{i}'
        g.bone(arm,(s*6,13,-5),'thorax').bone(hook,(s*8,7,-4),arm)
        c(arm,(s*6.4,13,-5),(6,7,6),COAL)
        strut(g,arm,(s*6,13,-4),(s*10,7,-4),4,RAW)
        strut(g,hook,(s*10,8,-4),(s*10,2,-10),4,COAL)
        strut(g,hook,(s*10,2,-10),(s*10,1.3,-14),2,FIRE)
        c(hook,(s*10,2.4,-14),(1,4,1),FIRE,(-20,0,0))
        c(arm,(s*8.6,15,-5),(2,5,2),IVORY,(0,0,-s*30))
        hip,shin=f'hip{i}',f'shin{i}'
        g.bone(hip,(s*3,9,9),'rump').bone(shin,(s*4,5,6),hip)
        strut(g,hip,(s*4,10,10),(s*4,5,6),4,RAW)
        strut(g,shin,(s*4,5,6),(s*4,4,12),2,COAL)
        strut(g,shin,(s*4,4,12),(s*4,1,10),2,IVORY)
        c(shin,(s*4,1,9),(3,2,4),COAL)
    return g


def clips(leech):
    idle=anim.Animation('idle',1.8 if leech else 2.2)
    walk=anim.Animation('crawl' if leech else 'prowl',1.1 if leech else .84)
    if leech:
        attack=anim.Animation('blister_spit',.83,False)
        weak=anim.Animation('rupture_swell',.6,False)
        for clip,amplitude in ((idle,.054),(walk,.039),(attack,.21),(weak,.31)):
            def swell(t,clip=clip,a=amplitude):
                f=(1-cos(tau*t))*.5 if clip.loop else t*t if clip==weak else sin(pi*min(t/.98,1))**.45
                return (1+a*f,1+1.3*a*f,1+a*f)
            clip.track('boil','scale',swell)
            for i,s in enumerate((-1,1)):
                clip.track('cage'+str(i),'rotation',lambda t,s=s,fn=swell:(0,0,-s*44*(fn(t)[0]-1)))
            for k,(x,y) in enumerate(((1,0),(0,1),(-1,0),(0,-1))):
                clip.track('lip'+str(k),'rotation',lambda t,x=x,y=y,fn=swell:(y*68*(fn(t)[0]-1),-x*68*(fn(t)[0]-1),0))
        walk.track('tail','rotation',lambda t:(0,18*sin(tau*t),0))
        for i in range(2):
            for k in range(3):
                walk.track(f'leg{i}{k}','rotation',lambda t,i=i,k=k:(0,14*sin(tau*t+pi*(i+k)),0))
        attack.track('mantle','rotation',lambda t:(5*sin(pi*t),0,0))
        attack.track('mantle','position',lambda t:(0,1.2*sin(pi*t),0))
        weak.track('mantle','rotation',lambda t:(0,0,4*t*sin(6*tau*t)))
    else:
        attack=anim.Animation('feral_pounce',.6,False)
        weak=anim.Animation('jaw_lock',2,False)
        idle.track('thorax','position',anim.breathe(.45))
        walk.track('thorax','position',anim.breathe(.38))
        attack.track('thorax','rotation',lambda t:(-14*sin(tau*t),0,0))
        weak.track('neck','rotation',lambda t:(16*sin(pi*t)**.3,0,3*sin(7*tau*t)))
        for clip in (idle,walk,attack,weak):
            clip.track('tongue','rotation',lambda t:(8*sin(2*tau*t),6*sin(tau*t),0))
            for i,s in enumerate((-1,1)):
                clip.track(f'rib{i}','rotation',lambda t,s=s:(0,0,s*7*(1-cos(tau*t))*.5))
                clip.track(f'jaw{i}','rotation',lambda t,s=s,a=clip:(0,-s*(36*sin(pi*t)**.18 if a==weak else
                    24*sin(pi*t) if a==attack else 3*(1-cos(tau*t))),0))
        for i,s in enumerate((-1,1)):
            for name,a in (('arm',13),('hip',-18),('shin',10)):
                walk.track(name+str(i),'rotation',lambda t,s=s,a=a:(a*s*sin(tau*t),0,0))
            walk.track('hook'+str(i),'rotation',lambda t,s=s:(max(0,s*25*cos(tau*t)),0,0))
            attack.track('arm'+str(i),'rotation',lambda t,s=s:(18*sin(pi*t),-s*14*sin(pi*t),0))
            attack.track('hip'+str(i),'rotation',lambda t:(-30*sin(pi*t),0,0))
    return idle,walk,attack,weak


def build():
    textures=[]
    for g in (leech(),maw()):
        files=g.export(ASSETS,seed=423,shell_limit=5)
        textures.extend(files[1:])
        actions=clips('boil' in g.bones)
        path=anim.export(ASSETS,g,*actions)
        for a in actions:
            moment=.25 if a.loop else .93 if a.name=='rupture_swell' else .5
            render(*files,PREVIEWS/f'{g.name}_{a.name}.png',path,f'animation.{g.name}.{a.name}',a.duration*moment,cell=314)
    sheet(textures,PREVIEWS/'fissure_atlas.png',2)
