"""Family sound-design themes shared by SinCrown cues.

A family owns the repeatable material of its sound world: the inharmonic partial
stack, the pulse or texture recipe, and the small voicing helpers built on it.
Cue bodies in sfx_builder keep only the choreography (which notes, when, how
loud). Edit one theme here to re-voice every cue in that family; the tests use
the same functions so synthesis and verification cannot drift.
"""
from math import tau

import numpy as np

from audio_pipeline.sfx_dsp import (
    RATE, additive, circular_reverb, envelope, filtered_noise, loop_crossfade,
    periodic_noise, reverb, snap_freq, stereo_ambient, timeline,
)


# ---------------------------------------------------------------- 嫉妒 · 碎镜
ENVY = {
    "glass_partials": ((1, .5, .23), (1.507, .26, .18), (2.67, .13, .092), (3.96, .075, .06)),
    "cast_glass_partials": ((1, .52, .22), (1.503, .37, .30), (2.71, .19, .13), (4.17, .11, .08)),
    "ultimate_partials": ((1, .78, .72), (2.008, .42, .86), (3.001, .35, .63),
                          (6, .16, .72), (9.1, .15, .58)),
    "resonance_partials": ((1, .58, .46), (2, .21, .31), (3.01, .13, .28)),
}


def envy_glass(t, hz):
    return additive(t, hz, ENVY["glass_partials"])


def envy_sweep(t, start, rate, attack, decay):
    return np.sin(2 * np.pi * (start * t + rate * t * t / 2)) * envelope(t, attack, decay)


# ---------------------------------------------------------------- 原罪共鸣 · 双音环
RESONANCE = {
    "ring_partials": ((1, .44, .41), (2, .34, .49), (3.01, .29, .38), (4.5, .16, .24)),
}


# ---------------------------------------------------------------- 祭坛 · 青铜与基座晶石
ALTAR = {
    "awaken_bronze_partials": ((1, .56, 1.16), (1.998, .42, 1.38), (2.401, .31, .89),
                               (3.011, .26, .74), (4.126, .16, .6), (5.44, .11, .25)),
    "awaken_crystal_partials": ((1, .18, .92), (1.503, .13, .87), (2.003, .09, .61)),
    "pedestal_glass_partials": ((1, .52, .102), (1.514, .32, .072), (2.744, .2, .043)),
}


# ---------------------------------------------------------------- 贪婪 · 金币与金库
GREED = {
    # (ratio, gain, decay multiplier); greed_strike scales them by the caller decay.
    "strike_partials": ((1, 1, 1), (2.43, .46, .54), (3.9, .22, .32), (5.21, .12, .25)),
    # 账簿翻页 + 金锤钟声：快速多声翻页在前，真实钟声在翻页过半时叠入，
    # 钟声移到原金锤 253 Hz 音高，立体声回响铺开声场；总长 2 s，末 0.6 s 淡出。
    "ledger": {
        "page_layer": "ledger_page_turn",
        "page_seconds": .70,
        "page_gain": .055,
        "page_shelf_hz": 3500.0,
        "page_shelf_db": -2.0,
        "bell_layer": "ledger_bell",
        "bell_seconds": 3.699,
        "bell_pitch": .335,
        "bell_gain": 1.10,
        "bell_low_hz": 150.0,
        "bell_low_db": 6.0,
        "bell_at": .33,
        "hall_layer": "ledger_hall_ir",
        "hall_seconds": 1.8,
        "wet": .38,
        "length": 2.0,
        "fade_out_start": 1.4,
    },
    # 点金震波：保留原有高频金色泛音，只把开头的低沉“杜”换成更清晰的深鼓。
    "midas": {
        "drum_layer": "midas_drum",
        "drum_seconds": .62,
        "drum_gain": 2.6,
        "shimmer_gain": .68,
        "crack_gain": 0.0,
        "length": 1.05,
    },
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
    "bloom_partials": ((1, .9, .7), (2.01, .59, .83), (6, .27, .78)),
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
    "heart_partials": ((1, .51, .7), (1.51, .23, .9)),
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
    "death_partials": ((1, 1, 1.3), (2.3, .5, .72)),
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
    "toll_partials": ((1, .64, .75), (2.01, .37, .82), (3, .31, .68), (4.49, .15, .5)),
}


def cross_impact(t, hz):
    return np.sin(tau * (hz * t + 4 * (1 - np.exp(-34 * t)))) * envelope(t, .003, .18)


def cross_glint(t, hz):
    return additive(t, hz, CROSS["glint_partials"])


# ---------------------------------------------------------------- 技能加点 / 界面 · 镜晶与石键
SKILL_UI = {
    # 以下四项现由 anyaudio_bank 专用层在 sfx_builder 中直接编排：
    #   skill_piano_unlock（技能解锁低音钢琴）、skill_stone_thud（石键重落）、
    #   greed_allocate（合唱团长音 C5 + 密集金币雨 + 心跳低鼓）、
    #   skill_snare_roll + skill_horn_fanfare（密集小军鼓滚奏接号角花彩，F#5/C#6 原音高）。
    # 保留主题键以便覆盖检查与目录继续识别 SKILL_UI 家族。
    # 层条目：(bank 层, 时长, 增益, 起始时刻, 音高/时长, 素材偏移, 低通 Hz 或 None)。
    "unlock_layers": (
        ("skill_piano_unlock", 2.5, .84, 0.0, 1.0, 0.0, None),
        ("skill_glass_shatter", .38, .56, 0.0, 1.0, 0.0, 5000),
    ),
    "click_layers": (
        ("skill_stone_thud", 1.0, 1.0, 0.0, 1.0, 0.0, 900),
    ),
    # 合唱团长音：C5（约中央 C 高八度）起势有力后持续渐弱，C4 铺底；
    # 叠密集金币雨与两下心跳低鼓。
    # 合唱层已在 bank 内烘好强起渐弱包络，这里只给层名与截取时长。
    "allocate_choir": ("skill_choir_c5", 2.1),
    # 金币雨排到 1.66 s：配合 1.85 s 主时长与 0.55 s 淡出，总长约 2.15 s。
    "allocate_coins": (
        ("skill_coin_soft", .16, .30, .05, .90, .02, 4800),
        ("skill_coin_soft", .15, .25, .11, 1.08, .08, 4800),
        ("skill_coin_soft", .16, .28, .18, .84, .00, 4600),
        ("skill_coin_soft", .15, .24, .24, 1.15, .12, 4800),
        ("skill_coin_soft", .16, .27, .31, .95, .04, 4600),
        ("skill_coin_soft", .15, .25, .37, 1.02, .10, 4800),
        ("skill_coin_soft", .16, .28, .43, .88, .02, 4600),
        ("skill_coin_soft", .15, .23, .49, 1.12, .08, 4800),
        ("skill_coin_soft", .16, .26, .55, .92, .00, 4600),
        ("skill_coin_soft", .15, .24, .61, 1.05, .10, 4800),
        ("skill_coin_soft", .16, .25, .68, .84, .04, 4600),
        ("skill_coin_soft", .15, .22, .75, 1.15, .12, 4800),
        ("skill_coin_soft", .16, .24, .82, .90, .02, 4600),
        ("skill_coin_soft", .15, .22, .89, 1.02, .08, 4800),
        ("skill_coin_soft", .16, .23, .96, .86, .00, 4600),
        ("skill_coin_soft", .15, .21, 1.03, 1.10, .10, 4800),
        ("skill_coin_soft", .16, .22, 1.10, .92, .04, 4600),
        ("skill_coin_soft", .15, .21, 1.17, 1.05, .12, 4800),
        ("skill_coin_soft", .16, .21, 1.24, .84, .02, 4600),
        ("skill_coin_soft", .15, .20, 1.31, 1.12, .08, 4800),
        ("skill_coin_soft", .16, .20, 1.38, .90, .00, 4600),
        ("skill_coin_soft", .15, .19, 1.45, 1.00, .10, 4800),
        ("skill_coin_soft", .16, .19, 1.52, .86, .04, 4600),
        ("skill_coin_soft", .15, .18, 1.59, 1.14, .12, 4800),
        ("skill_coin_soft", .16, .18, 1.66, .92, .02, 4600),
    ),
    "allocate_heart": ((54.0, .30, 0.0), (49.0, .18, .17), (56.0, .25, .62), (51.0, .15, .79)),
    # 先密集小军鼓滚奏，再号角花彩（F#5 740 Hz / C#6 1109 Hz，与原音高一致）。
    "stat_rise_layers": (
        ("skill_snare_roll", 1.24, .90, 0.0, 1.0, 0.0, None),
        ("skill_horn_fanfare", 2.05, .88, 1.08, 1.0, 0.0, None),
    ),
}


# ---------------------------------------------------------------- 环境声 · 三条循环与三组变体
AMBIENT = {
    "mirror_addition_glass_partials": ((1, .56, .65), (1.507, .19, .39), (2.71, .09, .23)),
    "treasury_addition_bell_partials": ((1, .72, 1.08), (2.013, .32, .89),
                                        (2.41, .19, .65), (4.13, .08, .49)),
    "treasury_addition_slide_partials": ((1, 1, .16), (2.43, .31, .08)),
}


def ambient_bed(seconds, seed, foundation, air, texture, modes, decay):
    """Shared bass, drifting room modes and two independent banks of diffuse air."""
    t = timeline(seconds)
    orbit = tau * t / seconds
    core = .68 * periodic_noise(seconds, *foundation, seed)
    for i, (hz, strength) in enumerate(modes):
        # Only integer turns in the carrier, vibrato and breath. No timed attacks.
        drift = .43 * np.sin(2 * orbit + i) + .21 * np.cos(3 * orbit - i)
        breath = .74 + .17 * np.sin(orbit + 2 * i) + .09 * np.cos(3 * orbit + i)
        core += strength * breath * np.sin(tau * snap_freq(hz, seconds) * t + drift + i)

    def bank(offset):
        breeze = periodic_noise(seconds, *air, seed + offset)
        breeze *= .84 + .09 * np.cos(2 * orbit + offset) + .07 * np.sin(5 * orbit - offset)
        # The high air has a free-running envelope. Fold just this layer, never
        # the periodic bass: overlapping coherent low modes would cause a swell.
        spray = periodic_noise(seconds + 3, *texture[:2], seed + offset + 1)
        u = timeline(seconds + 3)
        spray *= .72 + .18 * np.sin(.71 * u + offset) + .10 * np.cos(.31 * u)
        return core + breeze + texture[2] * loop_crossfade(spray)

    stereo = stereo_ambient(bank(1), bank(5))
    return circular_reverb(stereo, seed + 9, decay, .31)


def ambient_additions():
    """One-shots have their own reverb tails; biome RNG determines the spacing."""
    t = timeline(3.6)
    glass = sum(additive(np.maximum(t - at, 0), hz, AMBIENT["mirror_addition_glass_partials"])
                for at, hz in ((0, 988), (.173, 1480)))
    crystal = np.sin(tau * 659.25 * t + .17 * np.sin(29 * t)) * envelope(t, .14, .71)
    crystal += .4 * np.sin(tau * 1320.7 * t) * envelope(t, .26, .52)
    yield "mirror_ambient_addition", [reverb(glass, 1611, 1.6), reverb(crystal, 1612, 1.8)], \
        "远处碎镜与冷晶轻鸣", "Distant mirror shards and crystals chime"

    t = timeline(4.8)
    bell = additive(t, 146.83, AMBIENT["treasury_addition_bell_partials"])
    slide = filtered_noise(t, 430, 3100, 1710) * envelope(t, .074, .18)
    for at, hz, gain in ((.12, 1175, .33), (.31, 880, .21), (.365, 1319, .14)):
        slide += gain * additive(np.maximum(t - at, 0), hz, AMBIENT["treasury_addition_slide_partials"])
    yield "treasury_ambient_addition", [reverb(bell, 1711, 2.1), reverb(slide[:2 * RATE], 1712, 1.5)], \
        "库底传来钟声与金币轻响", "Vault bells and loose coins echo"

    t = timeline(2.9)
    bubbles = np.zeros_like(t)
    for at, hz in ((0, 91), (.39, 149), (.51, 108)):
        u = np.maximum(0, t - at)
        bubbles += np.sin(tau * hz * u * (1 + 3.8 * u)) * envelope(u, .005, .055)
        bubbles += filtered_noise(t, 250, 1750, hz) * envelope(u, .012, .077)
    vent = filtered_noise(t, 46, 460, 1810) + .16 * filtered_noise(t, 330, 1950, 1811)
    vent *= envelope(t, .18, .49)
    vent += .082 * np.sin(tau * (84 * t - 6 * t**2)) * envelope(t, .09, .37)
    yield "fissure_ambient_addition", [reverb(bubbles[:2 * RATE], 1812, .94), reverb(vent, 1813, 1.5)], \
        "岩浆泡迸裂，熔隙泄压", "Magma bubbles burst and vents growl"


BANQUET = {"rasp": .46}
GLUTTONY = {
    "bubbles": 17,
    # AnyAudio BaseSFX layers (prj_n1gxrnr0): layered recorded foley mixed with sub drops.
    # spec: (length_s, sub_hz, sub_gain, bubble_hz, bubble_gain, wet, peak, target_rms,
    #        layers=[(bank_id, seconds, gain, at, pitch, offset, cutoff, fade_in, fade_out)])
    "mass_specs": {
        "charge_crush": (
            1.15, 54, .72, 210, .22, .30, .82, .17,
            (
                ("maw_slam_body", .42, .95, 0.0, 0.94, 0.0, None, .001, .09),
                ("maw_step_b", .50, .62, 0.012, 0.90, 0.0, 5200, .002, .08),
                ("maw_rubble", 1.15, .72, .028, 0.96, 0.0, None, .003, .32),
                ("maw_landslide", .75, .26, .12, 1.05, .08, 3800, .02, .30),
            ),
        ),
        "trample_step": (
            0.88, 46, .88, 135, .20, .34, .80, .16,
            (
                ("maw_step_a", .85, .95, 0.0, 0.92, 0.0, None, .001, .22),
                ("maw_quake_bed", .88, .42, 0.0, 1.0, .2, 260, .01, .35),
                ("maw_landslide", .62, .24, .03, 1.08, .1, 2900, .01, .22),
            ),
        ),
        "impact_crater": (
            1.85, 40, 1.05, 165, .20, .40, .84, .18,
            (
                ("maw_boom_tail", 1.85, .92, 0.0, 0.90, 0.0, 5600, .002, .42),
                ("maw_slam_body", .40, .78, 0.0, 0.84, 0.0, 4200, .001, .08),
                ("maw_rubble", 1.45, .68, .02, 0.90, .05, None, .004, .42),
                ("maw_landslide", 1.20, .38, .08, 0.95, .05, 3400, .015, .30),
            ),
        ),
        "meteor_impact": (
            2.85, 34, 1.30, 92, .26, .52, .86, .19,
            (
                ("maw_boom_tail", 2.45, 1.05, 0.0, 0.78, 0.0, None, .002, .65),
                ("maw_flame_burst", 1.30, .88, 0.0, 0.90, 0.0, None, .006, .42),
                ("maw_slam_body", .40, .85, 0.0, 0.78, 0.0, 3600, .001, .09),
                ("maw_quake_bed", 2.70, .85, .02, 0.90, .3, 220, .02, .70),
                ("maw_rubble", 1.90, .62, .06, 0.85, .1, None, .01, .55),
            ),
        ),
        "meteor_fall": (
            1.35, 0, 0.0, 0, 0.0, .30, .72, .13,
            (
                ("maw_fall_whoosh", 1.30, .95, 0.0, 1.05, 0.0, None, .02, .35),
                ("maw_air_rise", 1.20, .72, .08, 0.95, .1, None, .02, .38),
            ),
        ),
    },
}


# --------------------------------------------------------------- 色欲 · 绯丝与荆棘
PRIDE = {"bell": ((1, .83, .32), (2.027, .43, .23), (2.94, .21, .17), (5.32, .13, .12)),
         "impact": ((1, .86, .12), (1.53, .36, .14), (3.19, .15, .07))}

LUST = {
    "cello": ((1, .78, .165), (2.002, .52, .115), (3.007, .33, .09), (4.02, .12, .06),
              (6.05, .22, .036), (9.12, .1, .024)),
    "harp": ((1, .58, .32), (2.001, .23, .19), (3.004, .14, .085), (5.02, .08, .04)),
    "strings": (0, 2, 3, 5, 7, 8, 11, 12, 14, 15, 17, 19),
    "thorns": ((0, 1), (.013, .6), (.037, .38), (.068, .17)),
}


# The garden shares the path’s playing techniques, but its marble galleries
# carry a softer, longer resonance and a second trail of barbs.
FIRMAMENT = {
    "marble": ((1,.8,.46),(2.72,.35,.17),(4.9,.22,.08),(6.31,.15,.04)),
    "air": ((1,.6,.63),(1.01,.31,.51),(2,.24,.33),(3.03,.14,.28)),
}
GARDEN = {
    "cello": ((1, .72, .23), (2.003, .60, .145), (3.01, .40, .11), (4.018, .19, .08),
              (5.03, .14, .058), (8.09, .09, .025)),
    "harp": ((1, .62, .46), (2.001, .22, .24), (3.004, .17, .16), (4.01, .09, .08)),
    "strings": (0, 1, 4, 5, 7, 8, 10, 12, 13, 16, 17, 19),
    "thorns": ((0, 1), (.009, .65), (.031, .33), (.065, .46), (.087, .22)),
    "porcelain": ((1, .68, .11), (2.68, .34, .075), (4.13, .23, .042), (6.58, .10, .017)),
}


# The stage answers the garden in D harmonic minor. Harder finger release,
# doubled bass partials and a second, delayed cluster of barbs.
LUCIFER = {
    "bell": ((1,.85,.53),(2.01,.52,.37),(2.71,.28,.19),(4.17,.24,.21),(6.76,.13,.12)),
    "brass": ((1,.77,.36),(1.003,.35,.4),(2,.34,.26),(3.02,.16,.17),(5,.1,.11)),
}

ASMODEUS = {
    "cello": ((1, .88, .29), (2.002, .69, .19), (3.01, .41, .13), (4.016, .24, .075),
              (6.04, .27, .051), (9.08, .14, .028)),
    "harp": ((1, .56, .38), (2.002, .29, .19), (3.006, .24, .125), (5.018, .15, .061)),
    "strings": (0, 2, 3, 5, 7, 8, 11, 12, 14, 15, 17, 19),
    "thorns": ((0, 1), (.007, .6), (.021, .34), (.072, .58), (.081, .36), (.104, .19)),
    "porcelain": GARDEN["porcelain"],
}


def lust_pizzicato(t, hz, at=0, *, theme=LUST):
    u = np.maximum(t - at, 0)
    string = additive(u, hz, theme["cello"])
    # Brief finger release, then the warm knock of the sound box.
    finger = filtered_noise(t, 850, 4800, 2800) * envelope(u, .0008, .008)
    box = np.sin(tau * (106*u - .56*np.exp(-82*u))) * envelope(u, .002, .042)
    return string + .65*finger + .38*box


def lust_gliss(t, root, start, span, count, *, theme=LUST):
    strings = theme["strings"][:count]
    if span < 0:
        strings = strings[::-1]
    wave = np.zeros_like(t)
    for i, interval in enumerate(strings):
        progress = i / (count - 1)
        at = start + abs(span) * progress**.86
        wave += (.7 - .25*progress) * additive(np.maximum(t-at, 0), root*2**(interval/12), theme["harp"])
    return wave


def lust_lash(t, at, seed, *, theme=LUST):
    # Silk swishes into a single crack, followed by successively quieter barbs.
    air = filtered_noise(t, 160, 2200, seed) * np.exp(-((t-at+.035)/.045)**2)
    grit = filtered_noise(t, 1050, 8200, seed+1)
    snap = np.zeros_like(t)
    for delay, gain in theme["thorns"]:
        u = np.maximum(t-at-delay, 0)
        flick = np.sin(tau * (98*u - 1.35*np.exp(-120*u)))
        snap += gain * (flick + 2*grit) * envelope(u, .00065, .014)
    return 1.65*air + snap


# ---------------------------------------------------------------- 懒惰 · 停摆
SLOTH = {
    "pendulum_partials": ((1, .76, .21), (2.04, .32, .11), (5.71, .19, .048), (13.2, .15, .017)),
    "chime_partials": ((1, .48, .55), (1.006, .23, .48), (2.76, .17, .37), (5.39, .08, .19)),
    "spring_partials": ((1, .35, .032), (2.31, .21, .019), (3.87, .13, .013)),
    "pressure_cutoff": 285,
    "rumble_band": (33, 109),
}


def sloth_pendulum(t, hz, period, beats):
    # The escapement alternates between two differently weighted stops.
    return sum(.76**i * additive(np.maximum(t - period*i, 0), hz * (1 if i % 2 == 0 else .84),
                                SLOTH["pendulum_partials"]) for i in range(beats))


def sloth_chimes(t, strikes):
    return sum(additive(np.maximum(t - at, 0), hz, SLOTH["chime_partials"]) for at, hz in strikes)


def sloth_spring(t, span, teeth):
    # Tighter spring tension shortens the ratchet interval and raises its pitch.
    wave = np.zeros_like(t)
    for progress in np.linspace(0, 1, teeth):
        at = span * (1.48*progress - .48*progress**2)
        u = np.maximum(t - at, 0)
        wave += additive(u, 480 + 390*progress, SLOTH["spring_partials"])
        wave += .28 * np.sin(tau * (160 + 85*progress) * u) * envelope(u, .001, .024)
    return wave


def sloth_pressure(t, hz, seed):
    drop = np.sin(tau * (hz*t - 3.2*np.exp(-24*t)))
    grit = filtered_noise(t, 43, SLOTH["pressure_cutoff"], seed)
    return (drop + 3.2*grit) * envelope(t, .008, .24)


def sloth_rumble(t, seed):
    bed = filtered_noise(t, *SLOTH["rumble_band"], seed)
    return 5 * bed * (1 + .3*np.sin(tau*2.1*t)) * envelope(t, .08, t[-1]*.43)


# --------------------------------------------------------------- 沉眠钟域
SLUMBER = {
    "stops": (88, 73),
    "tick_partials": ((1, .86, .17), (2.03, .43, .09), (7.61, .31, .028), (16.8, .26, .013)),
    "tube_partials": ((1, .58, .97), (1.007, .31, .83), (2.71, .21, .58), (5.32, .12, .29)),
    "bubble_bend": .96,
}


def slumber_tick(t, side):
    hz = SLUMBER["stops"][side]
    latch = filtered_noise(t, 690, 3700, 2600 + side) * envelope(t, .001, .012)
    return additive(t, hz, SLUMBER["tick_partials"]) + 1.2*latch


def slumber_tubes(t, strikes):
    # Detuned tube pairs beat slowly as the shorter upper modes die away.
    return sum(additive(np.maximum(t - at, 0), hz, SLUMBER["tube_partials"])
               for at, hz in strikes)


def slumber_bubbles(t, pops):
    wave = np.zeros_like(t)
    for at, hz, gain in pops:
        u = np.maximum(t - at, 0)
        # As the cavity collapses, its resonant frequency rises toward a ceiling.
        phase = tau * hz * (u + SLUMBER["bubble_bend"] * (u + .029*np.expm1(-u/.029)))
        wave += gain * (np.sin(phase) + .22*np.sin(2.05*phase)) * envelope(u, .002, .046)
    return wave


# --------------------------------------------------------------- Belphegor
BELPHEGOR = {
    "stops": (65, 51),
    "pendulum_partials": ((1, .84, .39), (2.01, .49, .24), (3.13, .32, .14),
                          (8.47, .28, .065), (19.8, .19, .024)),
    "pressure_cutoff": 210,
    "roll_band": (36, 152),
}


def belphegor_pendulum(t, strikes):
    # The two bronze stops ring at different depths, even as the beat slows.
    return sum(gain * additive(np.maximum(t-at, 0), BELPHEGOR["stops"][i % 2],
                               BELPHEGOR["pendulum_partials"])
               for i, (at, gain) in enumerate(strikes))


def belphegor_heave(t, seed):
    # A heavy body rocks up, creaks, and sinks back onto the ground.
    progress = t / t[-1]
    swell = np.sin(np.pi * progress)**2
    phase = tau * (43*t + 26*t[-1]*(progress**2 - 2*progress**3/3))
    creak = np.sin(2.07*phase + .63*np.sin(tau*5*t))
    friction = filtered_noise(t, *BELPHEGOR["roll_band"], seed)
    scrape = filtered_noise(t, 230, 930, seed+1) * (1 + .48*np.cos(5*phase))
    return swell * (np.sin(phase) + .58*creak + 6*friction + 1.65*scrape)


THEMES = {
    "BANQUET": BANQUET,
    "GLUTTONY": GLUTTONY,
    "PRIDE": PRIDE,
    "LUST": LUST,
    "FIRMAMENT": FIRMAMENT,
    "GARDEN": GARDEN,
    "ASMODEUS": ASMODEUS,
    "LUCIFER": LUCIFER,
    "SLOTH": SLOTH,
    "SLUMBER": SLUMBER,
    "BELPHEGOR": BELPHEGOR,
    "ENVY": ENVY,
    "RESONANCE": RESONANCE,
    "ALTAR": ALTAR,
    "GREED": GREED,
    "WRATH": WRATH,
    "RIFT": RIFT,
    "BOSS": BOSS,
    "TREASURY": TREASURY,
    "SOVEREIGN": SOVEREIGN,
    "FISSURE": FISSURE,
    "MOLOCH": MOLOCH,
    "GUIDANCE": GUIDANCE,
    "CROSS": CROSS,
    "SKILL_UI": SKILL_UI,
    "AMBIENT": AMBIENT,
}
