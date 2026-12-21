"""Family sound-design themes shared by SinCrown cues.

A family owns the repeatable material of its sound world: the inharmonic partial
stack, the pulse or texture recipe, and the small voicing helpers built on it.
Cue bodies in sfx_builder keep only the choreography (which notes, when, how
loud). Edit one theme here to re-voice every cue in that family; the tests use
the same functions so synthesis and verification cannot drift.
"""
from math import tau

import numpy as np

from audio_pipeline.sfx_dsp import RATE, additive, envelope, filtered_noise


# ---------------------------------------------------------------- 嫉妒 · 碎镜
ENVY = {
    "glass_partials": ((1, .5, .23), (1.507, .26, .18), (2.67, .13, .092), (3.96, .075, .06)),
}


def envy_glass(t, hz):
    return additive(t, hz, ENVY["glass_partials"])


def envy_sweep(t, start, rate, attack, decay):
    return np.sin(2 * np.pi * (start * t + rate * t * t / 2)) * envelope(t, attack, decay)


# ---------------------------------------------------------------- 贪婪 · 金币与金库
GREED = {
    # (ratio, gain, decay multiplier); greed_strike scales them by the caller decay.
    "strike_partials": ((1, 1, 1), (2.43, .46, .54), (3.9, .22, .32), (5.21, .12, .25)),
}


def greed_strike(t, hz, start=0, decay=.18):
    x = np.maximum(0, t - start)
    partials = [(ratio, gain, decay * scale) for ratio, gain, scale in GREED["strike_partials"]]
    return additive(x, hz, partials)


# ---------------------------------------------------------------- 暴怒 · 铁与炉渣
WRATH = {
    "iron_partials": ((1, .58, 1), (1.503, .38, .73), (2.76, .21, .5), (4.31, .13, .28)),
    "beat_harmonic": .3,
    "beat_harmonic_ratio": 1.98,
}


def wrath_beat(t, hz, decay=.14):
    body = np.sin(tau * (hz * t - 1.6 * np.exp(-t * 48)))
    body += WRATH["beat_harmonic"] * np.sin(tau * hz * WRATH["beat_harmonic_ratio"] * t)
    return body * envelope(t, .008, decay)


def wrath_iron(t, hz, decay):
    partials = [(ratio, gain, decay * scale) for ratio, gain, scale in WRATH["iron_partials"]]
    return additive(t, hz, partials)


def wrath_slag(t, seed, span):
    rng = np.random.default_rng(seed)
    hiss = filtered_noise(t, 600, 9800, seed)
    cracks = sum(envelope(np.maximum(t - start, 0), .0004, duration)
                 for start, duration in rng.uniform((0, .003), (span, .022), (16, 2)))
    return hiss * (.52 * envelope(t, .006, span * .52) + cracks * .66)


# ---------------------------------------------------------------- 倒影裂隙 · 门与潜行者
RIFT = {
    "metal_partials": ((1, .6, .32), (1.459, .34, .21), (2.712, .25, .16), (5.106, .12, .083)),
}


def rift_metal(t, hz):
    return additive(t, hz, RIFT["metal_partials"])


def rift_rush(t, delay, seed, low, high, attack, decay):
    return filtered_noise(t, low, high, seed) * envelope(np.maximum(t - delay, 0), attack, decay)


# ---------------------------------------------------------------- 无面窃影 · D–A–Eb 碎镜
BOSS = {
    "glass_partials": ((1, .52, .61), (1.012, .22, .39), (1.504, .31, .45),
                       (2.73, .12, .19), (4.11, .07, .11)),
    "choir_partials": ((1, .94, 1), (1.995, .4, .82), (3.013, .28, .9), (5, .15, .5)),
}


def boss_glass(t, hz):
    return additive(t, hz, BOSS["glass_partials"])


def boss_choir(t, hz, decay):
    partials = [(ratio, gain, decay * scale) for ratio, gain, scale in BOSS["choir_partials"]]
    return additive(t, hz, partials)


def boss_crack(t, seed, span):
    rng = np.random.default_rng(seed)
    out = filtered_noise(t, 940, 11500, seed) * envelope(t, .001, .071)
    for i in range(17):
        dt = np.maximum(t - span * (i / 17) ** 2, 0)
        out += boss_glass(dt, rng.uniform(720, 2380)) * np.exp(-dt / .15 - i / 9) * .64
    return out


def boss_depth(t, base, decay):
    return np.sin(tau * (base * t - 4.17 * np.exp(-33 * t))) * envelope(t, .002, decay)


# ---------------------------------------------------------------- 沉没圣库 · 黄铜与重铁
TREASURY = {
    "brass_partials": ((1, .62, .32), (2.12, .32, .19), (3.61, .16, .12), (5.22, .07, .08)),
    "iron_partials": ((1, .73, .41), (1.48, .38, .29), (3.35, .26, .19), (7.13, .12, .12)),
}

# ---------------------------------------------------------------- 玛门 · 金心与钟
SOVEREIGN = {
    "tone_partials": ((1, .74, .42), (1.49, .35, .28), (3.17, .16, .38), (5.43, .12, .12)),
}


def sovereign_tone(t, hz):
    return additive(t, hz, SOVEREIGN["tone_partials"])


# ---------------------------------------------------------------- 烬裂熔渊 · 矿鸣与沸泡
FISSURE = {
    "ring_partials": ((1, .52, .25), (1.54, .21, .33), (2.65, .18, .16), (4.07, .15, .4)),
}


def fissure_ring(t, hz):
    return additive(t, hz, FISSURE["ring_partials"])


def fissure_gurgle(t, seed, n):
    rng = np.random.default_rng(seed)
    out = filtered_noise(t, 160, 900, seed) * .42
    for delay, hz in zip(rng.uniform(0, t[-1] * .8, n), rng.uniform(135, 780, n)):
        u = np.maximum(0, t - delay)
        out += .34 * np.sin(tau * hz * u * (1 + 7 * u)) * envelope(u, .003, .022)
    return out


# ---------------------------------------------------------------- 摩洛克 · 血炉金属
MOLOCH = {
    "metal_partials": ((1, .43, .28), (1.72, .22, .46), (4.16, .19, .3), (6.33, .12, .19)),
}


def moloch_metal(t, hz):
    return additive(t, hz, MOLOCH["metal_partials"])


def moloch_impact(t):
    return np.sin(tau * (49 * t + 3.4 * (1 - np.exp(-19 * t)))) * envelope(t, .006, .29)


# ---------------------------------------------------------------- 启示录 · 指引钟声
GUIDANCE = {
    # (ratio, gain, decay multiplier); the tail partial keeps a fixed decay.
    "partials": ((1, .54, 1), (2.01, .18, .59)),
    "fixed_tail": (3.47, .08, .052),
}


def guidance_chime(t, hz, decay):
    partials = [(ratio, gain, decay * scale) for ratio, gain, scale in GUIDANCE["partials"]]
    partials.append(GUIDANCE["fixed_tail"])
    return additive(t, hz, partials)


# ---------------------------------------------------------------- 交叉反应 · 碎金与坠击
CROSS = {
    "glint_partials": ((1, .52, .23), (1.51, .25, .16), (2.76, .15, .09)),
}


def cross_impact(t, hz):
    return np.sin(tau * (hz * t + 4 * (1 - np.exp(-34 * t)))) * envelope(t, .003, .18)


def cross_glint(t, hz):
    return additive(t, hz, CROSS["glint_partials"])


# ---------------------------------------------------------------- 技能加点 / 界面 · 镜晶与石键
SKILL_UI = {
    # 技能解锁：晶阶上行的四音。改这里就是改整套技能解锁音高动机。
    "unlock_notes": ((0, 659.25), (.072, 987.77), (.164, 1318.51), (.26, 1975.53)),
    "unlock_partials": ((1, .4, .24), (2.01, .15, .11), (3.1, .08, .086)),
    # 石键：低频主体。
    "click_body_hz": 158,
    "click_body_partials": ((1, .42, .019), (2.29, .27, .012), (5.61, .15, .01)),
    # 财力加点：金秤落定的两枚音粒（延迟、音高、衰减）。
    "allocate_notes": ((987.77, 0, .08), (1479.98, .058, .094)),
}
