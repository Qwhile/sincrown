"""AnyAudio-assisted rework pass for non-boss, non-ambient SinCrown cues.

Design goals for the reset:
* less harsh high end (gentle high-shelf cut and a warmer low-mid shelf)
* less abrupt entry (short lead-in swell plus smoothed attack)
* richer, less uniform timbre (recorded AnyAudio layers, sub body, room tail,
  deterministic per-event variation of layer offset, pitch and gain)

Boss themes, Slumber, Garden and ambient sounds stay untouched. The
catalog decides scope, so every non-excluded event is covered automatically.
"""
import zlib
from math import tau
from pathlib import Path

import numpy as np

from audio_pipeline import sfx_catalog
from audio_pipeline.sfx_dsp import RATE, envelope, reverb, timeline
from audio_pipeline.sfx_layers import clip as _clip

BANK = Path(__file__).with_name("anyaudio_bank")
EXCLUDED_GROUPS = frozenset({"ambient"})
# Slumber and Garden are synthesized end to end; their warning cues must not acquire a lead-in.
EXCLUDED_THEMES = frozenset({"AMBIENT", "BOSS", "SOVEREIGN", "MOLOCH", "SLUMBER", "FIRMAMENT", "GARDEN", "BELPHEGOR", "ASMODEUS", "LUCIFER"})
# Skill-UI cues rebuilt directly in sfx_builder from dedicated AnyAudio bank
# layers; the generic rework pass would bury their new design under old accents.
RAW_EVENTS = frozenset({"ui_skill_unlock", "ui_click", "greed_allocate", "stat_rise",
                        "greed_ledger", "greed_midas", "sin_seed_crack", "sin_seed_birth", "sin_seed_prime",
                        "gluttony_charge_crush", "gluttony_trample_step", "gluttony_impact_crater",
                        "gluttony_meteor_impact", "gluttony_meteor_fall"})

# Lead = soft pre-swell (layer, seconds, gain); fade_ms is the dry-cue attack fade.
# accents = recorded AnyAudio layer snippets mixed around the onset.
# sub = (Hz, gain, decay seconds) for a soft low-frequency body.
# tone = (high shelf dB, shelf Hz, low shelf dB, shelf Hz).
PROFILES = {
    "ENVY": {
        "lead": ("air_magic", .12, .16),
        "accents": [("particles", .55, .22), ("ice_spell", .55, .14), ("sword_whoosh", .38, .15)],
        "sub": (56, .20, .28),
        "tone": (-5.2, 5200, 1.6, 170),
        "wet": .13, "tail": .50, "fade_ms": 9,
    },
    "RESONANCE": {
        "lead": ("air_low", .22, .18),
        "accents": [("bell", 1.6, .30), ("particles", .7, .16)],
        "sub": (49, .22, .50),
        "tone": (-4.8, 5600, 2.0, 160),
        "wet": .15, "tail": .65, "fade_ms": 12,
    },
    "ALTAR": {
        "lead": ("air_low", .20, .16),
        "accents": [("bell", 1.8, .30), ("light_gate", 1.3, .18), ("particles", .8, .14)],
        "sub": (46, .22, .55),
        "tone": (-4.8, 5600, 2.0, 160),
        "wet": .15, "tail": .65, "fade_ms": 12,
    },
    "RIFT": {
        "lead": ("air_magic", .14, .16),
        "accents": [("sword_whoosh", .40, .18), ("air_magic", .80, .16)],
        "sub": (58, .18, .32),
        "tone": (-5.2, 5200, 1.8, 170),
        "wet": .12, "tail": .48, "fade_ms": 10,
    },
    "GREED": {
        "lead": ("air_low", .12, .14),
        "accents": [("coins", .90, .18), ("metal_clash", .55, .12), ("chain", .50, .10)],
        "sub": (52, .20, .34),
        "tone": (-5.5, 4800, 2.0, 170),
        "wet": .11, "tail": .42, "fade_ms": 8,
    },
    "TREASURY": {
        "lead": ("air_low", .12, .14),
        "accents": [("metal_clash", .60, .16), ("chain", .55, .14), ("anvil", .60, .12),
                    ("coins", .80, .14)],
        "sub": (48, .22, .36),
        "tone": (-5.0, 5200, 2.2, 170),
        "wet": .12, "tail": .48, "fade_ms": 10,
    },
    "BANQUET": {
        "lead": ("air_low", .12, .08),
        "accents": [("punch_dull", .26, .13), ("plate_low", .58, .07)],
        "sub": (56, .18, .28),
        "tone": (-3.5, 5800, 1.8, 210),
        "wet": .13, "tail": .35, "fade_ms": 12,
    },
    "GLUTTONY": {
        "lead": ("air_low", .12, .09),
        "accents": [("punch_dull", .42, .16), ("plate_low", .46, .10)],
        "sub": (49, .21, .24),
        "tone": (-4.0, 5300, 1.6, 180),
        "wet": .09, "tail": .31, "fade_ms": 12,
    },
    "PRIDE": {
        "lead": ("plate_low", .018, .08),
        "accents": [("air_magic", .24, .08), ("particles", .32, .05)],
        "sub": (58, .10, .15),
        "tone": (-3.2, 6300, 1.3, 195),
        "wet": .16, "tail": .38, "fade_ms": 3,
    },
    "LUST": {
        "lead": ("air_magic", .025, .055),
        "accents": [("air_low", .35, .07), ("particles", .32, .06)],
        "sub": None,
        "tone": (-3.5, 5100, 1.2, 220),
        "wet": .11, "tail": .24, "fade_ms": 3,
    },
    "SLOTH": {
        "lead": ("air_low", .055, .10),
        "accents": [("plate_low", .45, .10), ("air_low", .65, .08)],
        "sub": (48, .12, .19),
        "tone": (-5.8, 3500, 1.5, 155),
        "wet": .14, "tail": .42, "fade_ms": 6,
    },
    "WRATH": {
        "lead": ("fire_whoosh", .16, .16),
        "accents": [("fire_crackle", .80, .16), ("sword_heavy", .50, .16),
                    ("metal_clash", .55, .12), ("punch_dull", .50, .12)],
        "sub": (44, .24, .38),
        "tone": (-5.5, 5000, 2.2, 160),
        "wet": .12, "tail": .48, "fade_ms": 10,
    },
    "FISSURE": {
        "lead": ("fire_whoosh", .15, .16),
        "accents": [("fire_crackle", .75, .16), ("fireball", .65, .13), ("air_low", .70, .14)],
        "sub": (42, .24, .36),
        "tone": (-5.3, 5000, 2.2, 160),
        "wet": .12, "tail": .48, "fade_ms": 10,
    },
    "CROSS": {
        "lead": ("air_low", .16, .16),
        "accents": [("sword_whoosh", .42, .16), ("metal_clash", .55, .16),
                    ("bell", .90, .12), ("boom_low", .70, .14)],
        "sub": (40, .26, .42),
        "tone": (-5.0, 5200, 2.2, 160),
        "wet": .13, "tail": .55, "fade_ms": 10,
    },
    "SKILL_UI": {
        "lead": ("particles", .025, .08),
        "accents": [("bell", .80, .16), ("particles", .35, .12)],
        "sub": None,
        "tone": (-5.0, 5200, 1.2, 180),
        "wet": .07, "tail": .25, "fade_ms": 4,
    },
    "GUIDANCE": {
        "lead": ("particles", .045, .10),
        "accents": [("bell", 1.0, .22), ("particles", .40, .12)],
        "sub": None,
        "tone": (-4.2, 5800, 1.4, 170),
        "wet": .10, "tail": .32, "fade_ms": 6,
    },
}

# GeneralUser GS 6/7 (harpsichord/clavinet) gives the envy path a recurring
# tritone motif: E-Bb-E-Bb, mirrored in low, coupled and high registers.
# These layers are appended after the per-event overrides so every ENVY/RIFT
# cue keeps the motif even when its accent list is customised.
MOTIFS = {
    "ENVY": [("envy_harpsi_motif", .70, .22), ("envy_clav_motif", .42, .16)],
    "RIFT": [("envy_coupled_motif", .65, .16), ("envy_clav_motif", .35, .12)],
}
MOTIF_OVERRIDES = {
    "envy_overload_burst": [("envy_clav_tear", .42, .85), ("envy_harpsi_high", .35, .52)],
    "mirror_sentinel_hurt": [("plate_low", .80, .95), ("body_thud", .45, .42),
                             ("envy_coupled_motif", .55, .14), ("envy_clav_motif", .34, .10)],
}

EXACT_OVERRIDES = {
    "lust_mark": {"lead": None, "accents": [("particles", .16, .035)], "wet": .045, "tail": .12},
    "lust_whip": {"accents": [("sword_whoosh", .29, .14)], "tail": .15},
    "lust_theater": {"accents": [("air_magic", 1.65, .18)], "wet": .24, "tail": .84},
    "lust_finale": {"accents": [("boom_low", .9, .17), ("particles", .62, .11)],
                    "sub": (46, .17, .28), "wet": .18, "tail": .7},
    "sloth_crush": {"accents": [("boom_low", .86, .22), ("body_thud", .44, .16)]},
    "sloth_mist": {"accents": [("air_magic", 1.25, .17)], "sub": None, "tail": .68},
    "sloth_finale": {"accents": [("rumble", 1.8, .26), ("bell", 1.6, .14)], "tail": .84},
    "altar_pedestal_place": {"lead": ("particles", .02, .08),
                             "accents": [("particles", .30, .18), ("panel_click", .10, .10)],
                             "sub": (72, .10, .16), "wet": .10, "tail": .30, "fade_ms": 4},
    "envy_steal": {"accents": [("air_magic", .55, .18), ("particles", .45, .14)]},
    "envy_mirror_shatter": {"accents": [("particles", .80, .26), ("ice_spell", .80, .18),
                                       ("sword_whoosh", .35, .12)]},
    "envy_shadow_swap": {"accents": [("sword_whoosh", .38, .18), ("air_magic", .45, .16)]},
    "envy_overload_warn": {"accents": [("bell", .80, .16), ("air_low", .70, .16)]},
    "envy_overload_burst": {"accents": [("impact_drum", 1.15, .36), ("boom_low", .85, .24),
                                       ("fireball", .55, .14), ("flesh_rip", .35, .12)],
                            "sub": (27, .32, .45), "tone": (7.0, 5200, 2.2, 140),
                            "wet": .10, "tail": .45, "fade_ms": 6},
    "envy_ultimate": {"accents": [("bell", 1.10, .18), ("air_low", .90, .16),
                                 ("particles", .70, .16)], "wet": .14, "tail": .60},
    "envy_resonance": {"accents": [("bell", .90, .18), ("particles", .50, .14)]},
    "mirror_cast": {"accents": [("particles", .45, .16), ("sword_whoosh", .30, .13)]},
    "mirror_sentinel_hurt": {"lead": ("air_magic", .10, .14),
                             "accents": [("metal_clash", .55, .07), ("sword_whoosh", .35, .08),
                                         ("air_magic", .40, .06)],
                             "sub": (72, .38, .22), "tone": (-5.4, 5400, 4.2, 140),
                             "wet": .10, "tail": .38, "fade_ms": 6},
    "greed_coin": {"accents": [("coins", .70, .16), ("anvil", .25, .06)],
                   "wet": .08, "tail": .30},
    "greed_vortex": {"accents": [("chain", .60, .17), ("coins", .60, .12)],
                    "wet": .13, "tail": .50},
    "greed_fever": {"accents": [("coins", .70, .18), ("anvil", .45, .12)]},
    "greed_pressure": {"accents": [("coins", .60, .16), ("boom_low", .60, .16)]},
    "greed_sovereignty": {"accents": [("bell", 1.0, .16), ("coins", .70, .12)],
                         "wet": .14, "tail": .60},
    "resonance_envy_greed": {"accents": [("coins", .60, .16), ("bell", .80, .16)]},
    "wrath_roar": {"accents": [("roar", .90, .20), ("fire_whoosh", .80, .14)]},
    "wrath_incarnate": {"accents": [("roar", .80, .14), ("fire_whoosh", 1.0, .14),
                                   ("bell", .80, .10)]},
    "wrath_leap": {"accents": [("body_thud", .45, .18), ("fire_crackle", .60, .14)]},
    "gold_shatter": {"accents": [("coins", .80, .20), ("metal_clash", .60, .18),
                                ("bell", .70, .12)]},
    "gold_vortex": {"accents": [("fire_whoosh", .90, .16), ("fireball", .70, .14),
                               ("chain", .50, .10)]},
    "blood_shadow": {"accents": [("sword_whoosh", .38, .16), ("sword_hit", .45, .16),
                                ("flesh_rip", .40, .12)]},
    "eclipse_trinity": {"accents": [("bell", 1.4, .18), ("boom_low", .90, .18),
                                   ("air_low", 1.1, .16), ("rumble", .70, .12)],
                       "wet": .14, "tail": .65},
}

PREFIX_OVERRIDES = (
    ("portal_", {"accents": [("light_gate", 1.0, .20), ("summon", .80, .14),
                            ("air_magic", .50, .12)], "wet": .14, "tail": .60}),
    ("hollow_stalker_", {"accents": [("howl", .60, .14), ("air_magic", .50, .15),
                                    ("sword_whoosh", .30, .12)]}),
    ("mirror_sentinel_", {"accents": [("metal_clash", .55, .16), ("sword_whoosh", .35, .15),
                                     ("air_magic", .40, .12)]}),
    ("gilded_taxman_", {"accents": [("coins", .55, .16), ("paper", .40, .14),
                                   ("anvil", .45, .10)]}),
    ("vault_warden_", {"accents": [("chain", .50, .14), ("metal_clash", .45, .14),
                                  ("anvil", .45, .12)]}),
    ("blister_leech_", {"accents": [("flesh_soft", .45, .15), ("fire_crackle", .55, .14),
                                   ("air_low", .50, .12)]}),
    ("maw_stalker_", {"accents": [("roar", .70, .14), ("fire_crackle", .55, .14),
                                 ("air_low", .50, .12)]}),
    ("wrath_", {"accents": [("fire_crackle", .65, .16), ("sword_heavy", .45, .16),
                           ("metal_clash", .45, .12), ("punch_dull", .35, .10)]}),
    ("resonance_wrath_", {"accents": [("fireball", .55, .14), ("fire_crackle", .55, .14),
                                     ("bell", .50, .12)]}),
)


def applies(event):
    """True for catalog events that are not ambient, boss or boss-adjacent themes."""
    record = sfx_catalog.EVENTS.get(event)
    if record is None or event in RAW_EVENTS:
        return False
    return record["group"] not in EXCLUDED_GROUPS and not EXCLUDED_THEMES.intersection(record["themes"])


def reworked_events():
    return [event for event in sfx_catalog.EVENTS if applies(event)]


def profile_for(event):
    record = sfx_catalog.EVENTS[event]
    theme = next(theme for theme in record["themes"] if theme in PROFILES)
    profile = dict(PROFILES[theme])
    profile["accents"] = list(profile["accents"])
    for prefix, override in PREFIX_OVERRIDES:
        if event.startswith(prefix):
            profile.update(override)
            break
    if event in EXACT_OVERRIDES:
        profile.update(EXACT_OVERRIDES[event])
    if event.endswith("_hurt"):
        # Short reaction cues should stay immediate even with the added layers.
        profile["wet"] = min(profile.get("wet", 0), .08)
        profile["tail"] = min(profile.get("tail", .4), .30)
        profile["accents"] = [(name, min(seconds, .45), gain)
                              for name, seconds, gain in profile["accents"]]
    profile["accents"] = list(profile["accents"])
    for name, seconds, gain in MOTIF_OVERRIDES.get(event, MOTIFS.get(theme, ())):
        profile["accents"].append((name, seconds, gain))
    return profile


def _fade(signal, fade_in, fade_out):
    signal = signal.copy()
    n = len(signal)
    fi = min(n // 2, max(1, int(fade_in * RATE)))
    fo = min(n // 2, max(1, int(fade_out * RATE)))
    if fi > 1:
        signal[:fi] *= .5 - .5 * np.cos(np.linspace(0, np.pi, fi))
    if fo > 1:
        signal[-fo:] *= .5 + .5 * np.cos(np.linspace(0, np.pi, fo))
    return signal


def _attack_seconds(signal):
    """10%-90% rise time of the 2 ms RMS envelope; used to keep slow cues gentle."""
    window = max(1, int(RATE * .002))
    energy = np.sqrt(np.maximum(
        np.convolve(signal * signal, np.ones(window) / window, mode="same"), 0))
    peak = float(energy.max()) if len(energy) else 0.0
    if peak <= 0:
        return 0.0
    start = int(np.argmax(energy >= .1 * peak))
    end = int(np.argmax(energy >= .9 * peak))
    return max(0.0, (end - start) / RATE)


def _place(mix, layer, at):
    start = max(0, int(round(at * RATE)))
    if not len(layer):
        return mix
    end = start + len(layer)
    if end > len(mix):
        mix = np.pad(mix, (0, end - len(mix)))
    mix[start:end] += layer
    return mix


def _make_lead(profile, rng):
    name, seconds, gain = profile["lead"]
    seconds *= rng.uniform(.85, 1.15)
    signal = _clip(name, seconds + .08, pitch=rng.uniform(.97, 1.03),
                   offset=rng.uniform(0, .12))
    t = np.arange(len(signal)) / RATE
    rise = np.clip(t / max(seconds, .01), 0, 1) ** 1.7
    tail = np.where(t > seconds, np.exp(-(t - seconds) / .035), 1.0)
    return signal * rise * tail * gain * rng.uniform(.85, 1.15), seconds


def _tone(signal, tone, rng):
    high_db, high_hz, low_db, low_hz = tone
    high_db += rng.uniform(-.5, .5)
    x = np.asarray(signal, dtype=float)
    n = len(x)
    if n < 8:
        return x
    spectrum = np.fft.rfft(x)
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    low = 10 ** (low_db / 20)
    high = 10 ** (high_db / 20)
    curve = (1 + (low - 1) / (1 + (freqs / low_hz) ** 2))
    curve *= 1 + (high - 1) * (freqs / high_hz) ** 4 / (1 + (freqs / high_hz) ** 4)
    return np.fft.irfft(spectrum * curve, n)


def _space(signal, seed, tail, wet):
    room = reverb(signal, seed, tail)
    out = np.zeros_like(room)
    out[:len(signal)] += (1 - wet) * signal
    out += wet * room
    return out


def revoice(event, dry):
    """Return a warmer, layered version of a cue; deterministic per event."""
    dry = np.asarray(dry, dtype=float)
    if dry.ndim == 2:
        # Non-ambient cues are mono; keep a safe path for future stereo cues.
        return np.column_stack([revoice(event, dry[:, c]) for c in range(dry.shape[1])])
    profile = profile_for(event)
    rng = np.random.default_rng(zlib.crc32(event.encode("utf-8")))
    peak = float(np.max(np.abs(dry))) or 1.0
    dry = dry * (.8 / peak)
    attack = _attack_seconds(dry)
    dry = _fade(dry, profile["fade_ms"] / 1000 * rng.uniform(.85, 1.15), .03)

    mix = np.zeros(1)
    lead_seconds = 0.0
    if profile.get("lead"):
        lead, lead_seconds = _make_lead(profile, rng)
        mix = _place(mix, lead, 0)
    mix = _place(mix, dry, lead_seconds)

    accents = profile["accents"]
    scale = .92 if len(accents) > 3 else 1.0
    for index, (name, seconds, gain) in enumerate(accents):
        layer = _clip(name, seconds * rng.uniform(.9, 1.1), pitch=rng.uniform(.96, 1.04),
                      offset=rng.uniform(0, .12))
        layer = _fade(layer, min(.35, max(.03, .35 * seconds)), .12) * gain * rng.uniform(.85, 1.15) * scale
        mix = _place(mix, layer, lead_seconds + rng.uniform(-.015, .025))

    if profile.get("sub"):
        hz, gain, decay = profile["sub"]
        hz *= rng.uniform(.95, 1.05)
        decay *= rng.uniform(.9, 1.1)
        t = timeline(decay * 3.0)
        sub = np.sin(tau * (hz * t + hz * .35 * (1 - np.exp(-16 * t))))
        sub = sub * envelope(t, .015, decay) * gain * rng.uniform(.85, 1.1)
        mix = _place(mix, sub, max(0.0, lead_seconds - .01))

    mix = _tone(mix, profile["tone"], rng)
    wet = profile.get("wet", 0) * rng.uniform(.9, 1.1)
    if wet > 0:
        mix = _space(mix, int(rng.integers(1, 2**31 - 1)), profile.get("tail", .6), wet)
    mix -= np.mean(mix)
    if attack > .01:
        t = np.arange(len(mix)) / RATE
        mix *= np.clip(t / (attack * 1.05), 0, 1) ** 1.15
    return _fade(mix, .004, .06)
