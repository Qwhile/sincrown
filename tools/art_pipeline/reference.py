"""An original floating mirror knight for checking rigging, shading, glow and occlusion."""
from math import pi

from . import anim_builder as anim
from .geo_builder import GeoBuilder


def mirror_knight():
    rig = GeoBuilder("mirror_knight", 128)
    dark, jade, cloth, silver = "obsidian", "emerald", "cloth", "mirror"
    rig.bone("root", (0, 0, 0)).bone("mantle", (0, 15, 0), "root")
    rig.cube("mantle", (0, 17, 0), (9, 10, 5), dark)
    rig.cube("mantle", (0, 13, 0), (10, 2, 6), silver)
    rig.cube("mantle", (0, 18, -3), (5, 5, 2), silver, (0, 0, 45))
    rig.cube("mantle", (0, 18, -4.6), (3, 3, 1), jade, (0, 0, 45))
    rig.cube("mantle", (0, 17.7, 3), (4, 4, 1), silver, (0, 0, 45))
    rig.cube("mantle", (0, 17.7, 3.7), (2, 2, 1), jade, (0, 0, 45))
    rig.cube("mantle", (0, 14, 3.7), (1, 5, 1), jade)
    rig.cube("mantle", (0, 10, 0), (7, 5, 4), cloth)
    rig.cube("mantle", (0, 8, -2), (3, 8, 1), dark)
    rig.cube("mantle", (0, 5, -2.8), (2, 2, 1), jade, (0, 0, 45))
    rig.cube("mantle", (0, 21, 0), (11, 3, 7), cloth)
    rig.bone("head", (0, 22, 0), "mantle")
    rig.cube("head", (0, 26, 0), (8, 8, 7), dark)
    rig.cube("head", (0, 25, -4), (5, 5, 1), silver, (0, 0, 45))
    rig.cube("head", (0, 26, -4.65), (6, 2, 1), dark)
    rig.cube("head", (0, 29, -4.1), (2, 2, 1), jade, (0, 0, 45))
    rig.cube("head", (0, 28, .4), (9, 1, 8), silver)
    rig.cube("head", (0, 27.9, 4.6), (2, 2, 1), jade, (0, 0, 45))
    for sign, side in ((-1, "left"), (1, "right")):
        rig.cube("head", (1.5*sign, 26, -5.2), (2, 1, 1), jade, (0, 0, 14*sign))
        rig.cube("head", (4*sign, 29, -.5), (2, 7, 3), silver, (0, 0, -23*sign))
        rig.cube("head", (5.5*sign, 33, -.5), (1, 4, 2), jade, (0, 0, -10*sign))
        rig.cube("mantle", (3.5*sign, 9, 3), (5, 13, 2), cloth, (-9, 0, 9*sign))
        rig.cube("mantle", (5.8*sign, 8, 4.2), (1, 12, 1), silver, (-9, 0, 9*sign))
        rig.cube("mantle", (3*sign, 18.7, 3.6), (6, 1, 1), silver, (0, 0, 35*sign))
        rig.cube("mantle", (3.4*sign, 20.5, -3.6), (5, 2, 1), dark, (0, 0, 35*sign))
        arm = f"arm_{side}"
        rig.bone(arm, (6*sign, 21, 0), "mantle", (0, 0, 10*sign))
        rig.cube(arm, (7*sign, 18, 0), (4, 8, 4), cloth)
        rig.cube(arm, (7*sign, 21, 0), (6, 4, 7), dark, (0, 0, 8*sign))
        rig.cube(arm, (7*sign, 22, -3.6), (6, 1, 1), silver)
        rig.cube(arm, (9*sign, 24, .5), (2, 6, 3), jade, (0, 0, -26*sign))
        rig.cube(arm, (7*sign, 14.5, 0), (5, 4, 5), dark)
        rig.cube(arm, (7*sign, 12, 0), (5, 1, 5), silver)
        rig.cube(arm, (7*sign, 14.5, -2.7), (1, 2, 1), jade)
        rig.cube(arm, (7*sign, 10, 0), (3, 3, 3), silver)
        rig.bone("wisp_"+side, (0, 14, 0), "root")
        rig.cube("wisp_"+side, (0, 14, 0), (2, 4, 2), jade, (0, 0, 26*sign))
    idle = anim.Animation("idle", 2.4).track("mantle", "position", anim.breathe(1.6))
    attack = anim.Animation("slash", .9, False).track("arm_right", "rotation", anim.slash())
    for clip in (idle, attack):
        for side, phase in (("left", pi), ("right", 0)):
            clip.track("wisp_"+side, "position", anim.orbit(15, phase, 2))
    return rig, idle, attack
