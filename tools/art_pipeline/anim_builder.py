"""Curves are sampled into finite XYZ keyframes in seconds, degrees and model pixels."""
from math import cos, sin, tau, isfinite
from pathlib import Path

from .common import write_json


def breathe(height=1.0):
    return lambda t: (0, height * (1 - cos(tau*t)) / 2, 0)


def slash(windup=-35, follow=92):
    def rotation(t):
        a, b, s = ((0, windup, t/.3) if t < .3 else
                   (windup, follow, (t-.3)/.2) if t < .5 else (follow, 0, (t-.5)/.5))
        angle = a + (b-a) * s*s*(3-2*s)
        return angle, angle * .24, -angle * .14
    return rotation


def orbit(radius, phase=0.0, lift=0.0):
    return lambda t: (radius*cos(tau*t + phase), lift*sin(2*tau*t), radius*sin(tau*t + phase))


class Animation:
    def __init__(self, name, duration, loop=True):
        if duration <= 0 or not isfinite(duration):
            raise ValueError("positive finite duration required")
        self.name = name
        self.duration = duration
        self.loop = loop
        self.bones = {}

    def track(self, bone, channel, curve, steps=20):
        if channel not in {"position", "rotation", "scale"} or steps < 1:
            raise ValueError("bad channel or sample count")
        frames = {}
        for i in range(steps + 1):
            t = i / steps
            value = curve(t)
            if len(value) != 3 or not all(isfinite(x) for x in value):
                raise ValueError("expected finite XYZ")
            frames[str(round(t * self.duration, 6))] = [round(x, 5) for x in value]
        if len(frames) != steps + 1:
            raise ValueError("curve sampling exceeds keyframe precision")
        self.bones.setdefault(bone, {})[channel] = frames
        return self


def export(assets: Path, model, *animations):
    clips = {}
    for clip in animations:
        if not clip.bones or not set(clip.bones) <= model.bones.keys():
            raise ValueError(f"{clip.name}: missing animation bones")
        key = f"animation.{model.name}.{clip.name}"
        if key in clips:
            raise ValueError(f"duplicate animation {key}")
        tracks = {name: {ch: ({t: model.angles(v) for t,v in frames.items()} if ch=="rotation" else frames)
                         for ch,frames in channels.items()} for name,channels in clip.bones.items()}
        clips[key] = {"loop": clip.loop, "animation_length": clip.duration, "bones": tracks}
    dest = assets / "animations" / f"{model.name}.animation.json"
    write_json(dest, {"format_version": "1.8.0", "animations": clips})
    return dest
