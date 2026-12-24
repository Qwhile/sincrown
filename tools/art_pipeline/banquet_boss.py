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
    b('root', (0,17,1))
    c('root', (0,18,2), (28,16,27), SHELL)
    b('abdomen', (0,24,10), 'root')
    for i in range(3):
        c('abdomen', (0,27+i,13+i*6), (31-6*i,25-4*i,10), SHELL, (-12,0,0))
        c('abdomen', (0,28+i,16+i*6), (29-6*i,26-4*i,8), GOLD)
        c('abdomen', (0,40-i,14+i*6), (7,5,6), HONEY)
    c('abdomen', (0,28,31), (8,8,10), HONEY, (-18,0,0))
    for i in range(8):
        a = tau*i/8
        c('abdomen', (8*cos(a),29+8*sin(a),32), (3,5,3), HONEY, (0,0,45*i))
    b('thorax', (0,19,0), 'root')
    c('thorax', (0,34,0), (33,31,25), SHELL)
    c('thorax', (0,34,-12), (27,25,9), 'lacquer')
    b('head', (0,47,0), 'thorax')
    c('head', (0,49,-3), (25,12,19), SHELL)
    c('head', (0,54,-9), (28,5,9), GOLD)
    c('head', (0,52,-14), (5,8,5), FANG, (0,0,45))
    b('crown', (0,54,-3), 'head')
    for i in range(-2,3):
        c('crown', (i*5,57,-4), (4,14-abs(i)*3,5), GOLD, (0,0,-i*9))
        c('crown', (i*5,61-abs(i)*1.5,-7), (3,4,3), HONEY, (0,0,45))
    b('core', (0,34,-17), 'thorax')
    c('core', (0,34,-17), (9,9,7), 'amethyst', (0,0,45))
    for a in (0,90,45,-45):
        c('core', (0,34,-21), (2,13 if a%90==0 else 8,2), HONEY, (0,0,a))
    c('core', (0,34,-22), (4,4,3), 'sunfire', (0,0,45))
    for sign,name in ((1,'upper'),(-1,'lower')):
        b(name, (0,34+10*sign,-11), 'thorax')
        c(name, (0,34+10*sign,-17), (23,6,13), SHELL)
        c(name, (0,34+11*sign,-23), (21,3,4), GOLD)
        for i in range(-2,3):
            c(name, (i*3.5,34+6*sign,-25), (3,6-abs(i)%2*2,3), FANG, (sign*9,0,0))
    for s,side in SIDES:
        eye, horn, wing, jaw, arm, claw = [n+'_'+side for n in ('eye','horn','wing','jaw','arm','claw')]
        b(eye, (s*7,49,-12), 'head')
        c(eye, (s*7,51,-16), (8,5,4), HONEY, (0,0,s*18))
        c(eye, (s*7,51,-18), (2,4,2), 'lacquer')
        b(horn, (s*11,50,0), 'head')
        c(horn, (s*15,54,-1), (5,15,6), FANG, (-14,0,-s*40))
        c(horn, (s*19,62,1), (3,10,4), GOLD, (20,0,s*9))
        b(wing, (s*12,42,8), 'thorax')
        for i in range(4):
            c(wing, (s*(23-i),51-i*4,14+i*3), (26-i*3,5,4), GOLD if i==0 else 'amethyst', (0,-s*22,s*(39-i*6)))
            c(wing, (s*(32-i*2),58-i*5.8,18+i*2.6), (4,4,4), HONEY, (0,0,45))
        b(jaw, (s*14,34,-11), 'thorax')
        c(jaw, (s*14,34,-17), (7,20,12), SHELL)
        c(jaw, (s*16,34,-22), (3,16,5), GOLD)
        for i in range(-2,3):
            c(jaw, (s*11.8,34+i*4,-23), (6,2,3), FANG, (0,s*12,0))
        b(arm, (s*16,40,1), 'thorax')
        c(arm, (s*21,33,0), (11,22,12), SHELL, (0,0,s*22))
        c(arm, (s*20,42,1), (13,10,15), GOLD)
        c(arm, (s*23,42,-7), (6,6,3), HONEY, (0,0,45))
        c(arm, (s*26,33,0), (3,9,4), HONEY, (0,0,s*22))
        c(arm, (s*21,37,6), (6,6,3), GOLD, (0,0,45))
        b(claw, (s*24,25,0), arm)
        c(claw, (s*25,21,-6), (11,12,18), SHELL, (-17,0,0))
        c(claw, (s*25,21,-11), (12,13,5), GOLD, (-17,0,0))
        for i in (-1,0,1):
            c(claw, (s*25+i*4,17,-17), (3,11,5), FANG, (54,0,0))
        for d in (-1,1):
            leg = ('front_' if d<0 else 'rear_')+side
            b(leg, (s*10,19,d*8), 'root')
            c(leg, (s*14,12,d*11), (10,18,10), SHELL, (-d*19,0,s*22))
            c(leg, (s*17,7,d*14), (10,7,11), GOLD)
            c(leg, (s*17,3,d*14-2), (11,6,11), SHELL)
            for k in (-1,1): c(leg, (s*17+3*k,2,d*14-7), (4,4,6), FANG)
    return g


def motions():
    durations = dict(idle=2, walk=1, bite_sweep=1.8, acid_slam=1.4, vacuum_feast=6,
                     gastric_boil=6, star_lunge=1, exposed_maw=2.5, stagger=4)
    for key,seconds in durations.items():
        clip = anim.Animation(key, seconds, key in ('idle','walk','star_lunge'))
        samples = round(seconds*20)
        def opening(t):
            if key=='bite_sweep': return sin(pi*min(1,t*1.8))**2
            if key=='exposed_maw': return min(1,t*12,(1-t)*16)
            if key in ('gastric_boil','vacuum_feast'): return min(1,t*9)*(.92+.08*sin(12*tau*t))
            if key=='star_lunge': return sin(pi*t)**2
            return .12+.09*sin(tau*t)
        def lift(t):
            if key=='stagger': return -5*min(1,t*6,(1-t)*6)
            if key=='acid_slam': return 8*sin(pi*min(t*1.4,1))**2-3*sin(pi*max(0,t*3.5-2.5))
            if key=='star_lunge': return 5*abs(sin(pi*t))
            return 1.5*sin(pi*t*(2 if key=='walk' else 1))**2
        def arm_pitch(t):
            if key=='gastric_boil': return 86*opening(t)
            if key=='star_lunge': return 54*opening(t)
            if key=='stagger': return -18*sin(pi*t)
            return (65 if key=='acid_slam' else 12)*max(0,lift(t))/8
        clip.track('thorax','position',lambda t:(0,lift(t),0),samples)
        clip.track('core','rotation',lambda t:(0,0,t*360*(4 if key=='gastric_boil' else 1)),samples)
        clip.track('core','scale',lambda t:(.72+.36*opening(t),)*3,samples)
        clip.track('abdomen','scale',lambda t:(1+(.22 if key=='gastric_boil' else .05)*sin(pi*t)**2,)*3)
        clip.track('head','rotation',lambda t:((-28 if key=='stagger' else 8)*sin(pi*t)**2,0,0))
        if key=='bite_sweep': clip.track('thorax','rotation',lambda t:(0,35*sin(tau*t),0),samples)
        for s,side in SIDES:
            clip.track('jaw_'+side,'position',lambda t:(s*5*opening(t),0,0),samples)
            clip.track('upper' if s==1 else 'lower','position',lambda t:(0,s*3.8*opening(t),0),samples)
            clip.track('wing_'+side,'rotation',lambda t:(0,s*15*sin(tau*t*seconds*3),-s*12*opening(t)),samples)
            clip.track('arm_'+side,'rotation',lambda t:(arm_pitch(t),0,s*18*opening(t)),samples)
            if key=='walk':
                for d,leg in ((-1,'front_'),(1,'rear_')):
                    clip.track(leg+side,'position',lambda t:(0,4*max(0,s*d*sin(tau*t)),4*d*s*cos(tau*t)))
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
    for clip,t in zip(clips,(.1,.24,.64,.4,2.1,4.2,.36,1.1,1.8),strict=True):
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
