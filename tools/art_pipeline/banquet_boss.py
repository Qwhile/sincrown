"""Beelzebub: a mobile reliquary with a star trapped between four jaws."""
from math import sin, cos, pi, tau
from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, read_json
from .geo_builder import GeoBuilder
from .preview_renderer import render, sheet
from .fissure_boss import sample_clearance

BOSS = 'star_eater_beelzebub'
SHELL, GOLD, HONEY, FANG = 'chitin', 'antique', 'nectar', 'bone'
SIDES = [(-1, 'left'), (1, 'right')]


def monarch():
    g = GeoBuilder(BOSS, 128, model_space=True, compact=True)
    b, c = g.bone, g.cube
    b('root', (0,23,2))
    c('root', (0,24,3), (16,14,17), SHELL)
    c('root', (0,25,9), (14,11,12), GOLD, (21,0,0))
    b('abdomen', (0,25,12), 'root')
    # Stagger the ventral plates around a low centre of mass, tapering to a venom lantern.
    for i,(z,y,w,h) in enumerate(((16,21,21,18),(23,21,24,21),(30,20,22,18),(36,18,16,14))):
        c('abdomen',(0,y,z),(w,h,15),SHELL,(12,0,45))
        c('abdomen',(0,y,z+2),(w+1,h+1,10),GOLD,(12,0,45))
        c('abdomen',(0,y+h*.67,z),(7,5,6),HONEY)
        for s,_ in SIDES:
            c('abdomen',(s*w*.59,y-2,z),(4,7,6),HONEY,(12,0,-s*22))
    c('abdomen',(0,16,41),(10,10,9),'amethyst',(18,0,45))
    c('abdomen',(0,14,46),(5,5,9),HONEY,(22,0,0))
    b('thorax', (0,26,0), 'root')
    c('thorax', (0,38,0), (26,23,20), SHELL,(-9,0,0))
    c('thorax', (0,37,-10), (29,26,14), 'lacquer')
    for i in range(3):
        c('thorax',(0,49+3*i,-2-2*i),(17-2*i,6,13),GOLD if i==1 else SHELL,(-21,0,0))
    b('head', (0,55,-6), 'thorax')
    c('head', (0,59,-9), (20,12,15), SHELL,(-12,0,0))
    c('head', (0,63,-11), (22,4,12), GOLD)
    c('head', (0,58,-17), (4,7,5), FANG, (0,0,45))
    b('crown', (0,64,-9), 'head')
    for i in range(-2,3):
        c('crown',(i*4,67,-9),(3,16-abs(i)*3,4),GOLD,(0,0,-i*13))
        c('crown',(i*5,73-abs(i)*1.8,-10),(3,4,3),'sunfire',(0,0,45))
    b('core', (0,37,-20), 'thorax')
    c('core', (0,37,-18), (11,11,8), 'amethyst', (0,0,45))
    for a in (0,90,45,-45):
        c('core',(0,37,-22),(2,16 if a%90==0 else 10,2),HONEY,(0,0,a))
    c('core',(0,37,-24),(6,6,4),'sunfire',(0,0,45))
    for sign,name in ((1,'upper'),(-1,'lower')):
        b(name, (0,37+12*sign,-11), 'thorax')
        c(name,(0,37+12*sign,-17),(23,7,11),SHELL,(sign*11,0,0))
        c(name,(0,37+13*sign,-23),(21,3,4),GOLD)
        c(name,(0,37+10*sign,-23),(19,3,4),'sinew')
        for i in range(-2,3):
            length = (3,5,7)[abs(i)]
            c(name,(i*4,37+(11-length/2)*sign,-26),(2,length,3),FANG,(sign*14,0,-i*6))
    for s,side in SIDES:
        eye, horn, wing, jaw, arm, claw = [n+'_'+side for n in ('eye','horn','wing','jaw','arm','claw')]
        b(eye,(s*7,59,-15),'head')
        c(eye,(s*7,59,-16),(9,7,5),'lacquer',(0,0,s*22))
        for x,y in ((5,58),(8,60),(9,57)):
            c(eye,(s*x,y,-19),(3,4,3),'sunfire' if x==5 else 'ruby',(0,0,45))
        c('head',(s*8,54,-17),(3,7,3),FANG,(32,0,s*25))
        c('head',(s*11,53,-21),(2,8,2),GOLD,(-48,0,-s*36))
        b(horn,(s*9,60,-6),'head')
        c(horn,(s*13,64,-5),(4,14,4),FANG,(14,0,-s*45))
        c(horn,(s*18,72,-3),(2,10,3),GOLD,(20,0,s*9))
        b(wing,(s*11,45,7),'thorax')
        # Swept forewing, shorter trailing fan, raised golden leading edges.
        for j,(pitch,yaw,length) in enumerate(((34,34,55),(4,53,45))):
            for i in range(4):
                a = (pitch-i*4)*pi/180
                u = (yaw+i*2)*pi/180
                span = length-(0,1,5,13)[i]
                r = span/2
                pos = (s*(11+r*cos(u)*cos(a)),45-2*j-i*1.4+r*cos(u)*sin(a),7+r*sin(u))
                c(wing,pos,(span,4 if i==0 else 6,4 if i==0 else 5),[GOLD,'amethyst',HONEY if j else 'amethyst',SHELL][i],
                  (0,-s*(yaw+i*2),s*(pitch-i*4)))
                if i in (0,2):
                    c(wing,(2*pos[0]-s*11,2*pos[1]-45+2*j+i*1.4,2*pos[2]-7),(4,5,4),HONEY,(0,0,45))
        b(jaw,(s*14,37,-11),'thorax')
        c(jaw,(s*14,37,-17),(8,21,11),SHELL)
        c(jaw,(s*16,37,-22),(3,17,5),GOLD)
        c(jaw,(s*12,37,-22),(4,18,4),'sinew')
        for i in range(-2,3):
            length=(4,6,3)[abs(i)]
            c(jaw,(s*(12.5-length/2),37+i*3.6,-24),(length,2,3),FANG,(0,s*16,s*i*8))
        b(arm,(s*14,44,0),'thorax')
        c(arm,(s*20,39,-5),(8,18,8),SHELL,(26,0,s*29))
        c(arm,(s*17,46,0),(10,10,12),GOLD,(0,0,45))
        c(arm,(s*20,46,-6),(5,5,4),HONEY,(0,0,45))
        b(claw,(s*24,32,-9),arm)
        c(claw,(s*24,30,-15),(8,9,16),SHELL,(-15,0,0))
        c(claw,(s*24,29,-20),(9,10,5),GOLD,(-15,0,0))
        for i in (-1,0,1):
            c(claw,(s*24+i*3,25,-25),(2,12-abs(i)*3,3),FANG,(56,0,-i*12))
        for d in (-1,1):
            leg = ('front_' if d<0 else 'rear_')+side
            b(leg,(s*7,23,3+d*5),'root')
            c(leg,(s*17,27,3+d*11),(6,24,6),SHELL,(d*30,0,-s*69))
            c(leg,(s*27,31,3+d*17),(8,8,8),GOLD,(0,0,45))
            c(leg,(s*27,32,3+d*21),(4,5,4),HONEY,(0,0,45))
            c(leg,(s*24,21,3+d*20),(5,24,5),SHELL,(-d*17,0,-s*16))
            c(leg,(s*21,10,3+d*23),(6,6,6),GOLD)
            c(leg,(s*25,6,3+d*25),(4,11,4),SHELL,(-d*22,0,s*43))
            c(leg,(s*29,2,3+d*28),(5,4,7),FANG)
    return g


def motions():
    durations = dict(idle=2, walk=1, bite_sweep=1.8, acid_slam=1.4, vacuum_feast=6,
                     gastric_boil=6, star_lunge=1, exposed_maw=2.5, stagger=4)
    for key,seconds in durations.items():
        clip = anim.Animation(key, seconds, key in ('idle','walk','star_lunge'))
        samples = round(seconds*20)
        def opening(t):
            if key=='bite_sweep': return sin(pi*min(1,t*1.05))**2
            if key=='exposed_maw': return min(1,t*12,(1-t)*16)
            if key in ('gastric_boil','vacuum_feast'): return min(1,t*9)*(.92+.08*sin(12*tau*t))
            if key=='star_lunge': return sin(pi*t)**2
            return .12+.09*sin(tau*t)
        def lift(t):
            if key=='stagger': return -5*min(1,t*6,(1-t)*6)
            if key=='acid_slam': return 8*sin(pi*min(t*1.5,1))**2-4*sin(pi*min(1,max(0,t*6-4)))
            if key=='star_lunge': return 5*abs(sin(pi*t))
            return 1.5*sin(pi*t*(2 if key=='walk' else 1))**2
        def arm_pitch(t):
            if key=='gastric_boil': return 86*opening(t)
            if key=='star_lunge': return 54*opening(t)
            if key=='stagger': return -18*sin(pi*t)
            return (65 if key=='acid_slam' else 12)*max(0,lift(t))/8
        clip.track('thorax','position',lambda t:(0,lift(t),0),samples)
        clip.track('core','rotation',lambda t:(0,0,t*360*(4 if key=='gastric_boil' else 1)),samples)
        clip.track('core','scale',lambda t:(.86+.25*opening(t),)*3,samples)
        clip.track('abdomen','scale',lambda t:(1+(.15 if key=='gastric_boil' else .05)*sin(pi*t)**2,)*3)
        clip.track('head','rotation',lambda t:((-28 if key=='stagger' else 8)*sin(pi*t)**2,0,0))
        if key=='bite_sweep': clip.track('thorax','rotation',lambda t:(0,38*sin(tau*t)*sin(pi*t),0),samples)
        for s,side in SIDES:
            clip.track('jaw_'+side,'position',lambda t:(s*6*opening(t),0,0),samples)
            clip.track('jaw_'+side,'rotation',lambda t:(0,-s*18*opening(t),0),samples)
            clip.track('upper' if s==1 else 'lower','position',lambda t:(0,s*3.6*opening(t),0),samples)
            clip.track('wing_'+side,'rotation',lambda t:(0,s*11*sin(tau*t*round(seconds*3)),s*(6*sin(tau*t*round(seconds*3))-9*opening(t))),samples)
            clip.track('arm_'+side,'rotation',lambda t:(arm_pitch(t),0,s*18*opening(t)),samples)
            if key=='walk':
                for d,leg in ((-1,'front_'),(1,'rear_')):
                    clip.track(leg+side,'position',lambda t:(0,4*max(0,s*d*sin(tau*t)),2.6*d*s*cos(tau*t)))
        yield clip


def node(gland):
    g = GeoBuilder('gastric_gland' if gland else 'star_morsel', 64, model_space=True, compact=True)
    b, c = g.bone, g.cube
    h = 26 if gland else 10
    b('root',(0,0,0))
    c('root',(0,h/2,0),(10,h,10), 'sinew' if gland else SHELL)
    b('seed',(0,h,0),'root')
    c('seed',(0,h,0),(12,12,12), HONEY, (0,0,45))
    c('seed',(0,h,0),(6,16,6),'sunfire')
    for i in range(6):
        a = tau*i/6
        name = f'sepal_{i}'
        b(name,(5*cos(a),h-7,5*sin(a)),'root')
        c(name,(7*cos(a),h-3,7*sin(a)),(4,12,4),GOLD if gland else SHELL,(0,-60*i,-19))
        c(name,(8*cos(a),h+3,8*sin(a)),(2,6,2),FANG,(0,-60*i,18))
        c(name,(9*cos(a),h-3,9*sin(a)),(3,5,2),'ruby' if not gland else 'sunfire',(0,-60*i,-19))
        if gland:
            c('root',(6*cos(a),10,6*sin(a)),(4,19,4),SHELL,(0,-60*i,8))
            c('root',(7*cos(a),10,7*sin(a)),(3,14,2),HONEY,(0,-60*i,8))
    pulse = anim.Animation('idle',1.2)
    pulse.track('seed','scale',lambda t:(1+.1*sin(tau*t*2),)*3,24)
    for i in range(6): pulse.track(f'sepal_{i}','rotation',lambda t:(0,0,6*sin(tau*t*2+i)))
    return g,pulse


def check_motion(geo, clips):
    pairs = [('upper','lower'), ('core','upper'), ('core','lower'), ('crown','core')]
    pairs += [(part+'_left',part+'_right') for part in ('jaw','eye','arm','claw','wing','horn','front','rear')]
    for _,side in SIDES:
        pairs += [('core',p+'_'+side) for p in ('jaw','eye','claw','wing')]
        pairs += [('front_'+side,'rear_'+side), ('horn_'+side,'claw_'+side)]
    return sample_clearance(geo, clips, pairs)


def build():
    rig = monarch()
    paths = rig.export(ASSETS, seed=673, shell_limit=18)
    clips = list(motions())
    motion = anim.export(ASSETS,rig,*clips)
    textures = list(paths[1:])
    for clip,t in zip(clips,(.1,.24,.82,.52,2.1,4.2,.56,1.1,1.8),strict=True):
        render(*paths,PREVIEWS/f'{BOSS}_{clip.name}.png',motion,f'animation.{BOSS}.{clip.name}',t,cell=360)
    for gland in (False,True):
        g, pulse = node(gland)
        files = g.export(ASSETS, seed=674, shell_limit=3)
        textures.extend(files[1:])
        render(*files,PREVIEWS/f'{g.name}.png',anim.export(ASSETS,g,pulse),time=.18,cell=290)
    sheet(textures,PREVIEWS/'banquet_boss_atlas.png',2)
    return check_motion(read_json(paths[0])['minecraft:geometry'][0],read_json(motion)['animations'])


if __name__=='__main__':
    print(build())
