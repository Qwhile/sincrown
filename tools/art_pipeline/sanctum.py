"""The Faceless Mimic and its looking glass. Dimensions in Bedrock pixels; front is -Z."""
from math import cos, pi, sin, tau

from . import anim_builder as anim
from .common import ASSETS, PREVIEWS, save_png
from PIL import Image
from .geo_builder import GeoBuilder
from .preview_renderer import render, sheet, transform
import numpy as np

O, C, S, G = "obsidian", "cloth", "mirror", "antique"
E, F, V, B, J = "emerald", "rime", "amethyst", "lacquer", "jadeglass"


def mimic():
    rig = GeoBuilder("faceless_mimic", 128, model_space=True)
    b, c = rig.bone, rig.cube
    b("root", (0, 24, 0))
    b("thorax", (0, 25, 0), "root")
    c("root", (0, 23, 0), (9, 5, 6), B)
    c("thorax", (0, 30, .2), (8, 12, 6), B)
    c("thorax", (0, 37, .4), (14, 9, 7), O)
    c("thorax", (0, 41, .6), (10, 4, 7), C)
    c("thorax", (0, 35, 4), (3, 14, 2), B)
    c("thorax", (0, 35, 5.1), (1, 10, 1), J)
    c("thorax", (0, 38, 5.4), (3, 3, 1), G, (0, 0, 45))
    c("thorax", (0, 38, 6), (2, 2, 1), V, (0, 0, 45))
    c("root", (0, 24, 0), (11, 2, 7), G)
    c("root", (0, 24, -4), (4, 4, 1), B, (0, 0, 45))
    c("root", (0, 24, -4.7), (2, 2, 1), V, (0, 0, 45))
    c("thorax", (0, 36, -3.4), (7, 7, 2), G, (0, 0, 45))
    c("thorax", (0, 36, -4.4), (6, 6, 2), B, (0, 0, 45))
    b("prism", (0, 36, -6), "thorax")
    c("prism", (0, 36, -6), (4, 4, 3), E, (0, 0, 45))
    c("prism", (0, 36, -7.5), (2, 2, 1), F, (0, 0, 45))
    b("hood", (0, 42, -.8), "thorax")
    c("hood", (0, 47, -.2), (10, 10, 9), B, (-7, 0, 0))
    c("hood", (0, 51, -.6), (8, 4, 8), C, (-10, 0, 0))
    c("hood", (0, 52.7, -.2), (5, 2, 6), C, (-9, 0, 0))
    c("hood", (0, 47, -4.9), (8, 8, 2), B)
    for s in (-1, 1):
        c("hood", (s*4.4, 46.8, -3.7), (2, 10, 5), C, (-8, 0, -s*8))
        c("hood", (s*2.6, 50.9, -5.5), (6, 2, 3), C, (0, 0, -s*29))
        c("hood", (s*2.6, 50.5, -7.05), (6, 1, 1), G, (0, 0, -s*29))
        c("hood", (s*4.6, 46.3, -6.25), (1, 7, 1), O, (0, 0, -s*9))
        c("hood", (s*4.7, 50.6, -.4), (2, 7, 3), O, (22, 0, -s*24))
        c("hood", (s*5.9, 53.3, .7), (1, 3, 2), G, (22, 0, -s*19))
        c("thorax", (s*5.9, 42, .7), (3, 7, 7), B, (10, 0, -s*36))
        c("thorax", (s*6, 42, -3), (2, 8, 1), G, (0, 0, -s*36))
        c("thorax", (s*5, 37, -3.2), (4, 7, 2), O, (0, 0, -s*31))
        for i in range(3):
            c("thorax", (s*(3+i*.55), 27.6+i*2.3, -3.15), (6, 2, 2), O, (0, 0, s*26))
            c("thorax", (s*(3+i*.55), 28.1+i*2.3, -4.12), (5, 1, 1), S if i==2 else B, (0, 0, s*26))
            c("thorax", (s*3.9, 33+i*2.6, 3.8), (7, 2, 2), O, (0, 0, s*31))
        c("thorax", (s*5.5, 40.2, 4.5), (8, 1, 1), G, (0, 0, s*24))
    # The empty half of the face is cut away, rather than painted black over the metal.
    c("hood", (-1.85, 48, -6.25), (4, 3, 1), S, (0, 0, 16))
    c("hood", (-2.35, 45.6, -6.1), (2, 4, 1), S, (0, 0, 15))
    c("hood", (-.28, 45.2, -6.4), (2, 5, 1), S, (0, 0, -13))
    c("hood", (1.44, 48.4, -6.1), (2, 2, 1), S, (0, 0, 32))
    c("hood", (2.5, 46.4, -6.15), (1, 3, 1), S, (0, 0, -32))
    c("hood", (-1.9, 47.35, -6.9), (4, 3, 1), B, (0, 0, -17))
    c("hood", (-1.95, 47.4, -7.45), (3, 1, 1), F, (0, 0, -17))
    c("hood", (-2.3, 46.55, -7.5), (1, 3, 1), J, (0, 0, 14))
    arms(rig)
    mantle(rig)
    halo(rig)
    return rig


def arms(rig):
    b, c = rig.bone, rig.cube
    for s, arm, wrist in ((-1, "sword_arm", "greatblade"), (1, "spell_arm", "talon")):
        b(arm, (s*7.5, 39, 0), "thorax")
        c(arm, (s*9.6, 34.7, 0), (5, 12, 5), B, (0, 0, s*18))
        c(arm, (s*10.4, 33, -2.4), (2, 7, 1), G, (0, 0, s*18))
        c(arm, (s*9.7, 39.4, 0), (8, 6, 8), O, (0, 0, -s*14))
        c(arm, (s*10.2, 40.8, -4), (8, 2, 1), G, (0, 0, -s*15))
        c(arm, (s*10.2, 38.7, -4.4), (4, 4, 1), B, (0, 0, 45))
        c(arm, (s*10.2, 38.7, -5), (2, 2, 1), E, (0, 0, 45))
        for i in range(2):
            c(arm, (s*(11+i*2), 42-i, 1+i), (2, 8-i*2, 4), O, (25, 0, -s*34))
        b(wrist, (s*11.2, 29.5, 0), arm)
        c(wrist, (s*11.2, 29.5, 0), (5, 5, 5), O)
    c("talon", (11.8, 24.7, 0), (4, 10, 4), B, (0, 0, 6))
    c("talon", (11.8, 25, -2.2), (2, 9, 1), J, (0, 0, 6))
    for i in range(3):
        c("talon", (12.8, 26.3-i*2.15, -.1), (5, 2, 5), O, (0, 0, 18))
        c("talon", (13.9, 26.7-i*2.15, -2.6), (2, 1, 1), G, (0, 0, 18))
    c("talon", (12.5, 19, 0), (6, 4, 3), O)
    c("talon", (12.5, 19, -1.7), (2, 2, 1), E, (0, 0, 45))
    for k in (-1.5, -.5, .5, 1.5):
        y = 15.7+.6*abs(k)
        c("talon", (12.5+k*1.8, y, 0), (1, 6, 2), S, (0, 0, k*7))
        c("talon", (12.5+k*2.1, y-4.2, -1), (1, 4, 1), J, (32, 0, k*3))
        c("talon", (12.5+k*2.15, y-6, -2.3), (1, 2, 1), F, (51, 0, 0))
    c("talon", (9.3, 17, -1.6), (1, 5, 2), S, (28, 0, -29))
    # Ferrule, recessed fuller, hooked teeth and a continuous luminous cutting edge.
    def blade(x, y, z, size, mat, roll=0):
        c("greatblade", (-11.2+x, y, z), size, mat, (0, 0, roll))
    blade(0, 26, 0, (7, 7, 5), B)
    blade(0, 27.8, 0, (8, 2, 6), G)
    blade(0, 26, -3, (5, 5, 1), O, 45)
    blade(0, 26, -3.6, (3, 3, 1), F, 45)
    blade(0, 16, 0, (6, 19, 3), J)
    blade(.8, 15.5, -1.55, (2, 17, 1), B)
    blade(-1.1, 15.5, -1.67, (2, 17, 1), E)
    blade(-2.9, 15.5, 0, (1, 19, 3), F)
    blade(-2, 6.7, 0, (4, 7, 2), J, -28)
    blade(-3.59, 5.8, 0, (1, 8, 2), F, -12)
    blade(-2.9, 4.6, 0, (2, 5, 1), E, -26)
    blade(-4.36, 2.3, 0, (1, 4, 1), F, -10)
    for i in range(4):
        blade(3, 10+i*4, 0, (2, 6, 2), O, -31)
        blade(4, 11+i*4, -.15, (1, 5, 2), J, -31)
        blade(-.3, 10+i*4, -1.99, (4, 1, 1), J, 34)
    blade(-4, 25.5, .2, (2, 8, 3), O, 25)
    blade(-5.6, 28.5, .2, (1, 5, 2), E, 25)


def mantle(rig):
    b, c = rig.bone, rig.cube
    for s in (-1, 1):
        knee = "knee_"+str(int(s>0))
        b(knee, (s*2.5, 22, 0), "root")
        c(knee, (s*2.5, 17, .4), (4, 11, 4), B)
        c(knee, (s*2.5, 12, 1), (4, 4, 4), O)
        c(knee, (s*2.5, 8, 2.7), (3, 8, 3), B, (-21, 0, 0))
    for i in range(4):
        name = f"hem_{i}"
        s, front = (-1 if i%2 else 1), i < 2
        x, z = s*(2.3 if front else 4), (-3 if front else 2)
        h = (15, 18, 19, 18)[i]
        b(name, (x, 24, z), "root")
        c(name, (x, 23-h/2, z), (6, h, 2), C)
        c(name, (x+s*2.6, 24-h/2, z-1.15), (1, h, 1), G if front else O)
        c(name, (x-s*.6, 22-h*.46, z-1.2), (2, h-3, 1), B)
        c(name, (x, 17, z-1.8), (3, 3, 1), J, (0, 0, 45))
        for k in (-1, 0, 1):
            c(name, (x+k*2, 23.8-h+k*.8, z+.14), (2, 4+(i+k)%3, 2), B if k==0 else C, (0, 0, s*9))
        c(name, (x, 26-h, z-1.25), (1, 5, 1), J)


def halo(rig):
    rig.bone("aureole", (0, 36, 12), "root")
    for i in range(7):
        name = f"shard_{i}"
        h = (10, 8, 11, 7, 10, 8, 9)[i]
        angle = tau*i/7 + .24
        px, py = 20*cos(angle), 36+17*sin(angle)
        rig.bone(name, (px, py, 12), "aureole")
        for x, y, z, size, mat, tilt in (
                (0, 0, 0, (4, h, 2), B, 0), (-1.7, 0, -.1, (1, h, 2), J, 0),
                (.4, .2, -1, (1, h-2, 1), E, 0), (-.5, 0, 1.1, (1, h-1, 1), E, 0),
                (-.8, h/2, .12, (2, 5, 2), J, 17), (.8, -h/2, -.13, (2, 4, 2), O, 17),
                (1.9, h*.36, -.18, (1, 4, 2), S, 16), (3.7, 2.8, 0, (1, 3, 1), E, -18)):
            rig.cube(name, (px+x, py+y, 12+z), size, mat, (0, 0, tilt))


def glass():
    g = GeoBuilder("envy_mirror", model_space=True)
    b, c = g.bone, g.cube
    b("root", (0, 0, 0))
    b("frame", (0, 5, 0), "root")
    b("iris", (0, 20, -2), "frame")
    c("root", (0, 1, 0), (17, 2, 7), O)
    c("root", (0, 2.4, 0), (15, 1, 6), G)
    c("root", (0, 3.8, 0), (13, 2, 5), B)
    c("frame", (0, 17, 0), (12, 25, 2), J)
    c("frame", (0, 28, .09), (9, 9, 2), J, (0, 0, 45))
    for y in (10, 29):
        c("frame", (0, y, -1.35), (2, 2, 1), G, (0, 0, 45))
        c("frame", (0, y, -1.9), (1, 1, 1), E)
    for s in (-1, 1):
        c("frame", (s*6.9, 17, 0), (3, 26, 4), O)
        c("frame", (s*5.85, 17, -2), (1, 25, 1), G)
        c("frame", (s*6.7, 18, 2), (1, 23, 1), G)
        for y in (6, 27):
            c("frame", (s*7, y, 0), (4, 3, 5), B)
            c("frame", (s*7, y+.5, -2.6), (3, 1, 1), G)
            c("frame", (s*7, y-.55, -2.7), (1, 1, 1), E)
        c("frame", (s*3.75, 32.3, .04*s), (3, 12, 4), O, (0, 0, 40*s))
        c("frame", (s*3.26, 31.7, -2), (1, 10, 1), G, (0, 0, 40*s))
        c("frame", (s*7.55, 31.4, 0), (2, 8, 2), G, (0, 0, -s*8))
        c("frame", (s*8.1, 35, 0), (1, 4, 1), J)
        c("frame", (s*4, 7.7, -1.67), (1, 8, 1), G, (0, 0, -s*33))
        for k in range(2):
            c("frame", (s*3, 14.5+k*9, -1.1), (1, 8, 1), B, (0, 0, s*(19-39*k)))
        c("frame", (s*3.2, 20, 1.2), (1, 15, 1), B, (0, 0, -s*22))
    c("frame", (0, 36.8, -.15), (4, 4, 4), G, (0, 0, 45))
    c("frame", (0, 37, -2), (2, 2, 1), E, (0, 0, 45))
    c("frame", (0, 39.8, 0), (1, 5, 1), G)
    c("frame", (0, 20, 1.3), (4, 4, 1), G, (0, 0, 45))
    c("iris", (0, 20, -1.7), (7, 7, 1), G, (0, 0, 45))
    c("iris", (0, 20, -2.3), (6, 6, 1), B, (0, 0, 45))
    c("iris", (0, 20, -2.9), (3, 5, 1), J)
    c("iris", (0, 20, -3.45), (1, 7, 1), F)
    return g


def ease(t):
    x = max(0, min(t, 1))
    return x*x*(3-2*x)


def pose(*keys):
    def frame(t):
        for (a, *start), (b, *end) in zip(keys, keys[1:]):
            if t <= b:
                return tuple(x+(y-x)*ease((t-a)/(b-a)) for x,y in zip(start,end))
        return keys[-1][1:]
    return frame


def motions():
    idle = anim.Animation("idle", 5.6)
    walk = anim.Animation("walk", 2.8)
    slash = anim.Animation("slash_combo", 1.6, False)
    guard = anim.Animation("mirror_retreat", 2, False)
    charge = anim.Animation("collapse_charge", 3.5, False)
    down = anim.Animation("staggered", 6, False)
    idle.track("root", "position", lambda t: (0, .8-.8*cos(tau*t*2), 0), 36)
    idle.track("thorax", "rotation", lambda t: (-3+2*sin(tau*t*2), 4*sin(tau*t), 0))
    idle.track("hood", "rotation", lambda t: (-4+4*sin(tau*t*2), 8*cos(tau*t), -4))
    walk.track("root", "position", lambda t: (0, .66+.59*sin(tau*t*2), 0))
    walk.track("thorax", "rotation", lambda t: (-18+2*sin(tau*t), -7, 0))
    walk.track("hood", "rotation", lambda t: (12, 7, 0))
    for s, arm, hand in ((-1, "sword_arm", "greatblade"), (1, "spell_arm", "talon")):
        idle.track(arm, "rotation", lambda t: (s*3+3*sin(tau*t*2), 0, s*6))
        idle.track(hand, "rotation", lambda t: (12+s*3+3*sin(tau*t*2), 0, s*(11+sin(tau*t)*3)))
        walk.track(arm, "rotation", lambda t: (s*14, 0, s*12))
        walk.track(hand, "rotation", lambda t: (6+6*s+3*cos(tau*t*2), 0, s*10))
        guard.track(arm, "rotation", lambda t: (65*ease(t*3), s*36*ease(t*3), s*13))
        guard.track(hand, "rotation", lambda t: (69*ease(t*2.5), s*32*ease(t*2.5), -s*21))
        charge.track(arm, "rotation", lambda t: (32*ease(t*3), 0, s*(7+118*ease(t*2.6)+1.6*sin(tau*t*26)*t)), 104)
        charge.track(hand, "rotation", lambda t: (16, 0, s*(10+29*ease(t*3))))
        down.track(arm, "rotation", lambda t: (28*ease(t*7), 0, s*21))
        down.track(hand, "rotation", lambda t: (9+22*ease(t*7), 0, s*27))

    # Impact at ticks 12 and 25. The three pre-impact ticks travel faster than the recoveries.
    slash.track("root", "position", pose((0,0,0,0),(.27,0,-.8,0),(.46,0,1,0),
                (.66,0,6,0),(.78,0,0,0),(1,0,.4,0)), 32)
    slash.track("thorax", "rotation", pose((0,-2,0,0),(.25,6,38,4),(.406,-12,-44,-9),
                (.65,15,16,4),(.78,-23,-8,6),(1,-3,0,0)), 32)
    slash.track("sword_arm", "rotation", pose((0,0,0,-7),(.25,33,30,-65),(.406,78,-36,-18),
                (.64,139,8,-17),(.78,49,12,-6),(1,0,0,-8)), 32)
    slash.track("greatblade", "rotation", pose((0,12,0,-11),(.25,38,50,-21),(.406,32,-65,16),
                (.64,24,0,0),(.78,11,-5,-17),(1,10,0,-11)), 32)
    slash.track("spell_arm", "rotation", lambda t: (22-27*sin(tau*t), 0, 23+25*sin(pi*t)))
    slash.track("talon", "rotation", lambda t: (16+6*cos(tau*t), 0, 13))
    guard.track("root", "position", lambda t: (0, 4*ease(t*2.6), 0))
    charge.track("root", "position", lambda t: (.28*t*sin(28*tau*t), 3*ease(t*3)+.37*t*cos(28*tau*t), 0),112)
    charge.track("hood", "rotation", lambda t: (23*ease(t*4), 0, 0))
    down.track("root", "position", lambda t: (0, -6.24*ease(t*9)+.26*sin(3*tau*t), 0), 54)
    down.track("thorax", "rotation", lambda t: (-32*ease(t*9), 0, 6), 54)
    down.track("hood", "rotation", lambda t: (-22*ease(t*9), 0, -7), 54)
    down.track("knee_1", "rotation", lambda t: (54*ease(t*8), 0, 0), 48)
    down.track("knee_0", "rotation", lambda t: (-33*ease(t*8), 0, 0), 48)
    return idle, walk, slash, guard, charge, down


def secondary(clip):
    down = clip.name == "staggered"
    charge = clip.name == "collapse_charge"
    guard = clip.name == "mirror_retreat"
    walk = clip.name == "walk"
    slash = clip.name == "slash_combo"
    turns = 1 if clip.loop else (.08 if down else clip.duration/5)
    clip.track("prism", "rotation", lambda t: (0, 0, 360*t*turns*(3 if charge else 2)), 40)
    clip.track("prism", "scale", lambda t: (1+.14*sin(tau*t*(7 if charge else 4)),)*3, 48)
    for i in range(4):
        s = -1 if i%2 else 1
        if down:
            clip.track(f"hem_{i}", "scale", lambda t: (1, 1-.28*ease(t*9), 1), 54)
        clip.track(f"hem_{i}", "rotation", lambda t: (
            (-32 if walk else -12 if i>=2 else 5) + 6*sin(tau*t*2+i) - (32*ease(t*8) if down else 0),
            s*7, s*(6+i*3+3*sin(tau*t+i))), 32)

    for i in range(7):
        phase = tau*i/7+.24
        def orbit(t):
            a = phase+tau*t*turns
            k = ease(t*6)
            r = 23+(i%3)*1.35 + 1.2*cos(2*a+i)
            if charge:
                r += 10*ease(2*t) + .5*sin(20*tau*t)
            if guard:
                r -= 8*ease(2*t)
            x = r*cos(a)
            y = (r-4)*sin(a) + (4*ease(t*2) if charge else 0)
            if down:
                x = x*(1+.24*k)
                y = y*(1-.64*k) - (11+3*(i%4))*k
            depth = 9 if walk or down else 3+17*ease(6*t)*ease(3-3*t) if slash else 3
            return x-20*cos(phase), y-17*sin(phase), depth+1.25*sin(a*2)
        clip.track(f"shard_{i}", "position", orbit, 80 if charge else 40)
        clip.track(f"shard_{i}", "rotation", lambda t: (
            12*sin(phase+tau*t*turns), 19*cos(phase+tau*t*turns),
            15+65*cos(phase+tau*t*turns) if not down else 40*sin(i*4)+15*t), 32)


def check_motion(geometry, clips, halo_names=("shard_",)):
    """Conservative cuboid bounds sampled at 20 Hz. Reject floor cuts and halo/body intersections."""
    corners = {}
    for bone in geometry["bones"]:
        points = []
        for cube in bone.get("cubes", []):
            pad = cube.get("inflate", 0)
            m = transform(cube, {}, 0)
            box = np.indices((2, 2, 2)).reshape(3, 8).T*(np.array(cube["size"])+2*pad)+cube["origin"]-pad
            points.append(box @ m[:3, :3].T + m[:3, 3])
        if points:
            corners[bone["name"]] = np.array(points)
    for name, clip in clips.items():
        for tick in range(1+round(clip["animation_length"]*20)):
            mats, body, halo = {}, [], []
            for bone in geometry["bones"]:
                n = bone["name"]
                m = mats.get(bone.get("parent"), np.eye(4)) @ transform(bone, clip["bones"].get(n, {}), tick/20)
                mats[n] = m
                if n not in corners:
                    continue
                pts = corners[n] @ m[:3, :3].T + m[:3, 3]
                if pts[...,1].min() < -.05:
                    raise ValueError(f"{name} tick {tick}: {n} below floor {pts[...,1].min():.2f}")
                (halo if n.startswith(halo_names) else body).append(pts)
            a, b = np.concatenate(halo), np.concatenate(body)
            gap = np.maximum(a.min(1)[:,None]-b.max(1), b.min(1)-a.max(1)[:,None])
            if np.any(gap.max(2) < 0):
                raise ValueError(f"{name} tick {tick}: halo overlaps body bounds")


def sigil():
    """Two broken concentric orbits and seven pointed stars. Leave the reflected face clear."""
    y, x = (np.indices((128, 128)) - 63.5) / 64
    r, a = np.hypot(x, y), np.arctan2(y, x)
    angle = (a + pi/7) % (tau/7) - pi/7
    tip = abs(r-.79)+1.7*abs(angle)
    rays = abs(r-.79) < .14*np.exp(-65*abs(angle))
    spokes = (tip < .137) & (tip > .103)
    line = ((abs(r-.79)<.008) | (abs(r-.738)<.006)) & (abs(angle)>.095)
    dashes = (abs(r-.853)<.011) & (np.cos(63*a)>.4) & (abs(angle)>.12)
    alpha = 78*np.exp(-((r-.77)/.11)**2)+62*np.exp(-((r-.52)/.24)**2)
    pixels = np.zeros((128, 128, 4), np.uint8)
    pixels[alpha>2,:3] = (20, 218, 150)
    pixels[...,3] = np.where(alpha>2, alpha, 0)
    pixels[spokes | line | dashes] = (42, 214, 159, 220)
    pixels[rays | (tip < .052)] = (184, 255, 240, 255)
    path = ASSETS/"textures/entity/mirror_sigil.png"
    save_png(Image.fromarray(pixels), path)
    sheet([path], PREVIEWS/"mirror_sigil.png", 1)


def build():
    sigil()
    textures = []
    boss = mimic()
    actions = motions()
    for clip in actions:
        secondary(clip)
    mirror = glass()
    idle = anim.Animation("idle", 2.8).track("frame", "rotation", lambda t: (2*sin(tau*t), 0, 0))
    pulse = anim.Animation("pulse", 1.2).track("iris", "scale", lambda t: (1.05+.17*sin(tau*t),)*3)
    pulse.track("frame", "position", anim.breathe(.85))
    pulse.track("iris", "rotation", lambda t: (0, 0, 7*sin(tau*t)))
    for rig, clips, times in ((boss, actions, (1.12, .76, .6, 1.24, 2.74, 1.4)), (mirror, (idle, pulse), (.7, .3))):
        paths = rig.export(ASSETS, compact=True)
        textures.extend(paths[1:])
        motion = anim.export(ASSETS, rig, *clips)
        for clip, time in zip(clips, times):
            render(*paths, PREVIEWS/f"{rig.name}_{clip.name}.png", motion,
                   f"animation.{rig.name}.{clip.name}", time, cell=466 if rig == boss else 376)
    sheet(textures, PREVIEWS/"sanctum_atlas.png", 2)


if __name__ == "__main__":
    build()
