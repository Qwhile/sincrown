"""Render spatial Vorbis cues and merge their event/subtitle registrations."""
import io
from functools import partial
from math import tau
import re
import sys
from pathlib import Path

import numpy as np
import soundfile as sf

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from art_pipeline.common import ASSETS, ROOT, read_json, write_json
from audio_pipeline.sfx_dsp import (
    RATE, additive, circular_reverb, envelope, filtered_noise, loop_crossfade,
    periodic_noise, reverb, rms, snap_freq, stereo_ambient, timeline,
)
from audio_pipeline import sfx_rework, sfx_themes
from audio_pipeline import sfx_layers


def mirror_cast():
    t = timeline(.92)
    glass = additive(t, 740, sfx_themes.ENVY["cast_glass_partials"])
    flash = filtered_noise(t, 2000, 13000, 13) * envelope(t, .0008, .032)
    lift = np.sin(2 * np.pi * (180 * t + 490 * t**2)) * envelope(t, .038, .088)
    return reverb(glass + .5 * lift + .46 * flash, 19)


def resonance():
    t = timeline(1.48)
    ring = additive(t, 246.94, sfx_themes.RESONANCE["ring_partials"])
    heart = np.sin(2 * np.pi * (56 * t + 3 * (1 - np.exp(-25 * t)))) * envelope(t, .009, .16)
    echo = np.pad(heart, (round(.213 * RATE), 0))[:len(t)]
    air = filtered_noise(t, 400, 2800, 37) * envelope(t, .07, .26)
    return reverb(.9 * heart + .56 * echo + ring + .54 * air, 22, .82)


def altar_awaken():
    t = timeline(4.1)
    bronze = additive(t, 110, sfx_themes.ALTAR["awaken_bronze_partials"])
    depths = np.sin(2*np.pi*(55*t + 2.5*(1 - np.exp(-14*t)))) * envelope(t, .025, .87)
    depths *= .7 + .3*np.cos(2*np.pi*3.4*t)
    strike = filtered_noise(t, 440, 4300, 90) * envelope(t, .001, .036)
    crystal = additive(np.maximum(t-.18, 0), 880, sfx_themes.ALTAR["awaken_crystal_partials"])
    return reverb(bronze + .87*depths + .74*strike + crystal, 51, 1.35)


def altar_pedestal_place():
    t = timeline(.47)
    chip = filtered_noise(t, 2700, 11900, 55)*envelope(t, .0005, .009)
    glass = additive(t, 1244.5, sfx_themes.ALTAR["pedestal_glass_partials"])
    knock = np.sin(2*np.pi*(180*t - 1.35*np.exp(-85*t)))*envelope(t, .001, .026)
    return reverb(.53*chip + glass + .8*knock, 57, .31)


def ui_skill_unlock():
    return reverb(layer_mix(sfx_themes.SKILL_UI["unlock_layers"], 2.0), 68, .42)


def layer_mix(specs, length):
    """Sum bank layers: (name, seconds, gain, at, pitch, offset, cutoff)."""
    mix = np.zeros(round(length * RATE))
    for name, seconds, gain, at, pitch, offset, cutoff in specs:
        wave = sfx_layers.clip(name, seconds, pitch=pitch, offset=offset)
        if cutoff:
            wave = sfx_layers.lowpass(wave, cutoff)
        wave = sfx_layers.fade(wave, .004, min(.09, seconds * .3))
        mix = sfx_layers.place(mix, wave, at, gain)
    return mix[:round(length * RATE)]


def heartbeat(specs, length):
    """Soft lub-dub low drum: (hz, gain, at); a short downward pitch drop."""
    mix = np.zeros(round(length * RATE))
    for hz, gain, at in specs:
        t = timeline(.42)
        body = np.sin(tau * (hz * t - 1.4 * (1 - np.exp(-30 * t))))
        body += .28 * np.sin(tau * (hz * 2.02 * t - 1.4 * (1 - np.exp(-30 * t))))
        body *= envelope(t, .0035, .15)
        mix = sfx_layers.place(mix, body, at, gain)
    return mix[:round(length * RATE)]


def shaped_layer(layer, seconds, attack=.02, fade_start=0.0, power=1.2,
                 cutoff=None, pitch=1.0, offset=0.0):
    """Clip a bank layer with a quick attack and a long downward swell."""
    wave = sfx_layers.clip(layer, seconds, pitch=pitch, offset=offset)
    if cutoff:
        wave = sfx_layers.lowpass(wave, cutoff)
    n = len(wave)
    if n < 2:
        return wave
    t = np.arange(n) / RATE
    total = t[-1]
    env = np.ones(n)
    ai = min(n // 2, max(1, int(attack * RATE)))
    env[:ai] = np.linspace(0, 1, ai) ** 1.3
    start = max(fade_start, attack)
    if total > start:
        down = t >= start
        env[down] *= np.clip(1 - (t[down] - start) / (total - start), 0, 1) ** power
    return wave * env


def fade_edges(signal, fade_in=.02, fade_out=.35, power=1.4):
    """Apply an overall fade-in/fade-out to a finished dry cue."""
    wave = np.array(signal, dtype=float, copy=True)
    n = len(wave)
    if n < 2:
        return wave
    fi = min(n // 2, max(1, int(fade_in * RATE)))
    fo = min(n - fi, max(1, int(fade_out * RATE)))
    ramp_in = np.linspace(0, 1, fi) ** power
    ramp_out = np.linspace(1, 0, fo) ** power
    wave[:fi] *= ramp_in if wave.ndim == 1 else ramp_in[:, None]
    wave[-fo:] *= ramp_out if wave.ndim == 1 else ramp_out[:, None]
    return wave


def ui_click():
    return reverb(layer_mix(sfx_themes.SKILL_UI["click_layers"], .92), 74, .14)


def stat_rise():
    roll = shaped_layer("skill_snare_roll", 1.24, attack=.015, fade_start=.90, power=1.2)
    horn = shaped_layer("skill_horn_fanfare", 2.05, attack=.02, fade_start=1.35, power=1.2)
    mix = np.zeros(round(3.05 * RATE))
    mix = sfx_layers.place(mix, roll, 0.0, .85)
    mix = sfx_layers.place(mix, horn, 1.08, 1.0)
    return fade_edges(reverb(mix, 1342, .30), .03, .55)


def greed_allocate():
    """Choir C5 long note (strong entry, fading), dense coin rain and a soft heartbeat drum."""
    spec = sfx_themes.SKILL_UI
    length = 1.85
    choir_layer, choir_seconds = spec["allocate_choir"]
    voice = sfx_layers.clip(choir_layer, choir_seconds)
    voice = np.pad(voice, (0, max(0, round(length * RATE) - len(voice))))
    voice = voice[:round(length * RATE)]
    coins = layer_mix(spec["allocate_coins"], length)
    heart = heartbeat(spec["allocate_heart"], length)
    # Choir carries; dense coins rain over it, heartbeat sits underneath.
    mix = reverb(voice * .95 + coins * 1.30 + heart * .30, 412, .24)
    return fade_edges(mix, .004, .55, power=1.3)


def _stereo_shelf(signal, hz, db, order=2):
    """Gentle high shelf for stereo buffers."""
    gain = 10 ** (db / 20)
    out = np.empty_like(signal)
    for channel in range(signal.shape[1]):
        x = signal[:, channel]
        pad = np.pad(x, (0, int(.05 * RATE)))
        freqs = np.fft.rfftfreq(len(pad), 1 / RATE)
        curve = 1 + (gain - 1) * (freqs ** order / (freqs ** order + hz ** order))
        out[:, channel] = np.fft.irfft(np.fft.rfft(pad) * curve, len(pad))[:len(x)]
    return out


def _widen(stereo, taps=((.018, .28), (.037, -.20), (.071, .12))):
    """Break a nearly-mono source into left/right with short reflection taps."""
    mid = stereo.mean(axis=1)
    left = mid.copy()
    right = mid.copy()
    for delay, amount in taps:
        d = int(delay * RATE)
        if d < len(mid):
            right[d:] += amount * mid[:len(mid) - d]
    return np.column_stack((left + .10 * mid, right + .10 * mid))


def _convolve_stereo(dry, impulse):
    n = len(dry) + len(impulse) - 1
    out = np.zeros((n, 2))
    for channel in range(2):
        out[:, channel] = np.fft.irfft(
            np.fft.rfft(dry[:, channel], n) * np.fft.rfft(impulse[:, channel], n), n)
    return out


def greed_ledger():
    """Rapid multi-page flip, then a real bell at the old hammer pitch in a wide stereo hall."""
    spec = sfx_themes.GREED["ledger"]
    page = sfx_layers.clip(spec["page_layer"], spec["page_seconds"])
    page = _stereo_shelf(page, spec["page_shelf_hz"], spec["page_shelf_db"])
    page = sfx_layers.fade(page, .0015, .08)
    # Keep the paper soft: scale to a fixed RMS instead of its own peak so its
    # loudness is set directly against the bell that enters over it.
    page = page * (spec["page_gain"] / (rms(page) or 1.0))
    bell = sfx_layers.clip(spec["bell_layer"], spec["bell_seconds"], pitch=spec["bell_pitch"])
    if spec.get("bell_low_db"):
        bell = _stereo_shelf(bell, spec["bell_low_hz"], spec["bell_low_db"])
    bell = _widen(bell)
    bell = sfx_layers.fade(bell, .001, .35)
    bell *= spec["bell_gain"] / (np.max(np.abs(bell)) or 1.0)
    start = spec["bell_at"]
    length = int(spec["length"] * RATE)
    dry = np.zeros((max(length, int(start * RATE) + len(bell)), 2))
    dry[:len(page)] += page
    offset = int(start * RATE)
    count = min(len(bell), len(dry) - offset)
    dry[offset:offset + count] += bell[:count]
    hall = sfx_layers.clip(spec["hall_layer"], spec["hall_seconds"])
    wet = _convolve_stereo(dry, hall)
    wet *= .9 / (np.max(np.abs(wet)) or 1.0)
    dry *= .8 / (np.max(np.abs(dry)) or 1.0)
    mix = np.zeros((max(len(dry), len(wet)), 2))
    mix[:len(dry)] += (1 - spec["wet"]) * dry
    mix[:len(wet)] += spec["wet"] * wet
    mix = mix[:int(spec["length"] * RATE)].copy()
    t = np.arange(len(mix)) / RATE
    f0 = spec["fade_out_start"]
    tail = t >= f0
    mix[tail] *= np.clip(1 - (t[tail] - f0) / max(1e-6, len(mix) / RATE - f0), 0, 1)[:, None] ** 1.6
    mix *= .82 / (np.max(np.abs(mix)) or 1.0)
    return mix


def greed_midas():
    """Deep clean drum under the original golden shimmer; highs kept untouched."""
    spec = sfx_themes.GREED["midas"]
    t = timeline(spec["length"])
    shimmer = sum(sfx_themes.greed_strike(t, hz, .045 * i, .19) for i, hz in
                   enumerate((370, 554, 740, 1109, 1480, 2218)))
    drum = sfx_layers.clip(spec["drum_layer"], spec["drum_seconds"])
    drum = sfx_layers.fade(drum, .001, .12)
    # The cue is peak-normalised on encode, so drive the drum hard to make it
    # sit clearly in front of the shimmer without changing the shimmer level.
    drum = drum * (spec["drum_gain"] / (np.max(np.abs(drum)) or 1.0))
    mix = np.zeros(len(t))
    mix[:len(drum)] += drum
    mix += spec["shimmer_gain"] * shimmer
    if spec.get("crack_gain"):
        mix += spec["crack_gain"] * filtered_noise(t, 410, 4600, 404) * envelope(t, .002, .08)
    return reverb(mix, 405)


def envy_cues():
    glass = sfx_themes.envy_glass
    sweep = sfx_themes.envy_sweep

    t = timeline(.74)
    breath = filtered_noise(t, 870, 7300, 120)*envelope(np.maximum(.23-t,0),.007,.058)
    intake = sweep(t,194,3150,.14,.084)*2.8
    glints = sum(glass(np.maximum(t-delay,0),hz) for delay,hz in ((.14,1244),(.18,1864),(.237,2489)))
    yield "steal", reverb(breath+intake+.54*glints,132,.32), "灵息倒流", "Essence drawn in"

    t = timeline(1.16)
    shards = filtered_noise(t,1900,13800,99)*envelope(t,.001,.08)
    for i,hz in enumerate((690,1113,2170,1601,2467,2915,3083,1702,1054,2022,3357,2380)):
        dt = np.maximum(t-.0036*i*i,0)
        shards += (glass(dt,hz)+filtered_noise(t,2600,8900,170+i)*envelope(dt,.001,.012))*np.exp(-i/8)
    yield "mirror_shatter", reverb(shards+sweep(t,240,-740,.001,.065),141,.53), "碎镜连锁崩裂", "Mirrors shatter"

    t = timeline(.63)
    wind = filtered_noise(t,160,1750,59)*envelope(t,.06,.085)
    swap = .58*sweep(t,410,-1820,.021,.085) + sweep(np.maximum(t-.114,0),96,-105,.002,.083)
    yield "shadow_swap", reverb(2.1*wind + swap + .2*glass(t,988),91,.41), "影身破风换位", "Shadows exchange places"

    t = timeline(1.36)
    warning = np.zeros_like(t)
    for delay,hz in ((0,87.3),(.21,92.5),(.62,87.3),(.79,92.5)):
        dt = np.maximum(t-delay,0)
        warning += sweep(dt,hz,-125,.006,.102)+.4*glass(dt,hz*6)+.19*glass(dt,hz*6.2)
    yield "overload_warn", reverb(warning,183,.42), "妒火失衡：脉动警告", "Envy overload pulses"

    t = timeline(1.26)
    blast = filtered_noise(t,95,4800,156)*envelope(t,.004,.125)
    boom = np.sin(2*np.pi*(51*t+4.5*(1-np.exp(-40*t))))*envelope(t,.002,.21)
    yield "overload_burst", reverb(boom+blast+.3*glass(t,739),94,.74), "妒火迸裂", "Envy erupts"

    t = timeline(2.8)
    wave = additive(t,61.735, sfx_themes.ENVY["ultimate_partials"])
    wave *= .75 + .25*np.sin(2*np.pi*(2*t+3*t*t))
    wave += filtered_noise(t,70,4200,203)*envelope(t,.012,.32)
    wave += sum(.35*glass(np.maximum(t-i*.057,0),hz) for i,hz in enumerate((493.88,740,987.77,1480)))
    yield "ultimate", reverb(wave,229,1.34), "万象窃影展开", "Omniscient Mimicry unfolds"

    t = timeline(1.56)
    chord = sum(additive(np.maximum(t-i*.105,0),hz, sfx_themes.ENVY["resonance_partials"])
                for i,hz in enumerate((587.33,880)))
    yield "resonance", reverb(chord+.22*glass(np.maximum(t-.23,0),1760),214,.76), "竞逐共鸣和弦", "Rivals resonate"


def greed_cues():
    """A stamped coin and a low vault bell recur through all eight cues."""
    strike = sfx_themes.greed_strike

    t = timeline(.54)
    coins = sum(g*strike(t,f,at,.1) for at,f,g in [(0,1470,1),(.048,1980,.75),(.133,1648,.54),(.19,2100,.32)])
    yield "coin", reverb(coins,401,.21), "罪金币叮当作响", "Sin coins clink"

    yield "ledger", greed_ledger(), \
        "账簿翻动，钟声响起", "Ledger turns, a bell tolls"

    yield "midas", greed_midas(), "点金震波穿过岩层", "Gilding ripples through stone"

    t = timeline(3.75)
    phase = tau*(1.4*t+.64*t*t)
    wind = filtered_noise(t,160,2500,406) * (.65+.29*np.cos(phase))
    storm = wind + .13*np.sin(tau*(100*t+18*t*t)+3*np.sin(phase))
    storm += .16*sum(strike(t,740+80*i,.31*i,.23) for i in range(12))
    yield "vortex", reverb(storm*np.sin(np.pi*t/3.75)**.55,407,.33), "聚宝漩涡呼啸", "Hoard vortex whistles"

    t = timeline(1.38)
    alarm = sum(strike(t,554 if i%2 else 415,at,.17) for i,at in enumerate((0,.29,.53,.73,.89)))
    yield "fever", reverb(alarm,408,.4), "暴富狂潮：金钟急鸣", "Gold rush: bells quicken"

    t = timeline(1.35)
    chain = filtered_noise(t,520,7200,409)*envelope(t,.001,.12)
    crash = np.sin(tau*(48*t-4*np.exp(-21*t))) * envelope(t,.004,.38)
    yield "pressure", reverb(chain+crash+.54*strike(t,142,0,.31),410,.7), "黄金重压：金库崩落", "Crushing gold: vault buckles"

    t = timeline(2.4)
    chord = sum(strike(t,hz,.083*i,.67) for i,hz in enumerate((92.5,138.6,185,277.2,370,466.2,740)))
    halo = np.sin(tau*554.36*t+.7*np.sin(t*21))*envelope(t,.39,.78)
    yield "sovereignty", reverb(chord+.8*halo,411,1.08), "黄金王权展开", "Golden Sovereignty unfurls"

    yield "allocate", greed_allocate(), \
        "金币洒落，财力分配", "Coins cascade, wealth assigned"


def beelzebub_cues():
    # The aspirated wind and the boiling double pulse share the full six-second cast.
    t = timeline(6)
    x = t / 6
    breath = filtered_noise(t, 72, 1560, 2401)
    fizz = filtered_noise(t, 1100, 5200, 2402)
    swell = np.minimum(1, t*6) * (.4+.6*x) * np.minimum(1, (6-t)*30)
    air = breath*(1+.24*np.sin(44*t)) + .21*fizz*x + .13*np.sin(tau*(37*t+6*t*t))
    yield 'vacuum_feast', air*swell, '鲸吞吸风', 'draws in a gale'
    phase = (t+7*x*x) % 1
    pump = envelope(phase, .012, .105) + .64*envelope(np.maximum(0, phase-.27), .008, .084)
    rumble = np.sin(tau*(62*t+1.4*t*t)) + .38*np.sin(tau*117*t) + 1.1*breath
    bubbles = (.3*breath+.15*fizz)*(1+np.sin(93*t+4*np.sin(18*t)))
    yield 'gastric_boil', (pump*rumble+bubbles)*swell, '胃腺沸腾，心跳加速', 'gastric heartbeat accelerates'
    for i,(name,span,hz,zh,en) in enumerate((
            ('summon',2.7,82,'破壳降临','bursts from its shell'),
            ('bite_sweep',1.1,118,'巨颚横扫','sweeps its jaws'),
            ('regurgitate',1.8,151,'反刍星核','spits out a star'),
            ('bite',.94,63,'巨口咬合','snaps its maw shut'),
            ('stagger',1.55,93,'饥饿倒地','collapses in hunger'),
            ('rage',2.2,126,'狂暴蜕变','sheds its carapace'),
            ('death',3.6,55,'星宴崩散','breaks apart'))):
        t = timeline(span)
        grit = filtered_noise(t, 125, 1650, 2410+i)
        shell = filtered_noise(t, 1500, 8800, 2430+i)
        u = np.maximum(0, t-(.26 if name=='bite_sweep' else .085))
        jaw = (shell+.52*grit)*(envelope(u,.001,.055)+.47*envelope(np.maximum(0,u-.06),.002,.03))
        thud = np.sin(tau*(46*u+3*(1-np.exp(-36*u))))*envelope(u,.004,.17)
        bend = .26 if name=='rage' else -.37
        phase = tau*hz*(t+bend*t*t/span)+1.2*np.sin(83*t)
        growl = np.tanh(np.sin(phase)+.46*np.sin(phase*1.92)+grit)*(.47+grit)
        if name in ('bite','bite_sweep'):
            dry = 1.65*jaw+thud+grit*envelope(t,.1,.19)*(2.3 if name=='bite_sweep' else .6)
        elif name=='regurgitate':
            dry = (grit+.26*np.sin(phase+3*np.sin(134*t)))*envelope(t,.04,.5)+jaw
            dry += .3*np.sin(tau*(370*u+134*u*u))*envelope(u,.012,.28)
        else:
            dry = growl*envelope(t,.07,span*.37)+.55*jaw+.35*thud
            if name=='death': dry += (grit+.17*shell)*np.exp(-t)*(.5+.5*np.sin(63*t))
            if name=='stagger': dry += .7*thud
        yield name, reverb(dry, 2490+i, .56), zh, en


def banquet_cues():
    yield "banquet_ambient", sfx_themes.ambient_bed(
        32, 2350, (37, 127), (92, 322), (380, 1500, .29),
        [(48.99, .52), (73.42, .31), (98, .20), (293.66, .07)], 5.2
    ), "腐蜜饕渊：巨胃搏动", "A vast stomach pulses", .55, .079
    t = timeline(2.6)
    drops = []
    for i in range(2):
        wave = filtered_noise(t, 85, 335, 2370+i)*envelope(t, .32, .58)
        for delay in (.22, .4+i*.3, 1.31):
            dt = np.maximum(0, t-delay)
            wave += np.sin(tau*dt*(213+81*i+dt*1140))*envelope(dt, .008, .066)
        drops.append(reverb(wave, 2380+i, .8))
    yield "banquet_ambient_addition", drops, "腐蜜滴落", "Rotten honey drips"
    for i, (key, length, pitch, bend, zh, en) in enumerate((
        ("grub_idle", .85, 163, 40, "蜜囊蠕魔蠕动", "Grub squirms"),
        ("grub_hurt", .54, 310, -145, "蜜囊蠕魔受伤", "Grub hurts"),
        ("grub_spit", .81, 216, 180, "蜜囊蠕魔喷酸", "Grub spits acid"),
        ("grub_burst", .94, 135, -64, "星蜜迸裂", "Star honey bursts"),
        ("attendant_idle", 1.23, 68, 12, "饥颚侍者磨牙", "Attendant grinds its teeth"),
        ("attendant_hurt", .61, 140, -53, "饥颚侍者受伤", "Attendant hurts"),
        ("attendant_death", 1.56, 120, -84, "饥颚侍者倒下", "Attendant falls"),
        ("attendant_gorge", .79, 89, 56, "饥颚侍者张口", "Attendant lunges"),
        ("attendant_choke", 1.07, 176, -113, "饥颚侍者噎住", "Attendant chokes"),
        ("banquet_resonance", 1.48, 98, 28, "星宴共鸣", "Star feast resonates"))):
        t = timeline(length)
        rumble = filtered_noise(t, 70, pitch*4, 2400+i)
        phase = tau*t*(pitch + bend*t/(2*length)) + .7*np.sin(tau*t*(6+i))
        voice = np.sin(phase) + .35*np.sin(phase*2.01)
        if key.endswith("choke"):
            voice *= np.maximum(0, np.sin(tau*t*3.5))
        rasp = filtered_noise(t, 910, 7200, 2450+i)*envelope(t, .004, .11 if i!=2 else .36)
        wave = (.5*voice + rumble)*envelope(t, .028, .36*length) + rasp*sfx_themes.BANQUET["rasp"]
        yield key, reverb(np.tanh(wave), 2500+i, .36), zh, en


def gluttony_cues():
    for i,(key,length,fall,crunch,zh,en) in enumerate((
        ('bite',.62,110,.8,'裂颚合拢','Jaws snap shut'),
        ('stomp',1.14,68,.55,'巨躯震踏','Titan stomps'),
        ('belch',1.05,153,.18,'胃酸喷涌','Bile sprays'),
        ('eclipse',2.05,48,.08,'巨胃鲸吞星光','Maw inhales starlight'),
        ('burst_maw',1.63,80,.9,'星烬震爆','Star cinders detonate'),
        ('gulp',.48,215,.1,'咕咚吞咽','Maw gulps'),
        ('feast',1.22,95,.23,'过饱狂宴','Feast churns'),
        ('backlash',.84,126,.4,'胀腹反噬','Stomach recoils'),
        ('release',.91,178,.28,'完美泄压','Pressure vents'))):
        t=timeline(length)
        params=sfx_themes.GLUTTONY
        low=filtered_noise(t,42,fall*2,1800+i)*envelope(t,.012,length*.31)
        teeth=filtered_noise(t,1300,9300,1900+i)*envelope(t,.002,.041)*crunch
        breath=filtered_noise(t,280,2450,2000+i)*envelope(t,length*.18,length*.25)
        if key=='eclipse': breath=breath[::-1].copy()
        wave=low+teeth+breath*(1-crunch)*.65
        rng=np.random.default_rng(i+2100)
        for _ in range(round(length*params['bubbles'])):
            dt=np.maximum(0,t-rng.uniform(.01,length*.72))
            wave += .24*np.sin(tau*(dt*rng.uniform(fall,fall*3)+dt**2*950))*envelope(dt,.004,.018)
        yield key,reverb(np.tanh(wave),2200+i,.25),zh,en


def gluttony_mass_cues():
    """Five mass-impact events with 2 recorded AnyAudio variants each."""
    specs = sfx_themes.GLUTTONY["mass_specs"]
    labels = {
        "charge_crush": ("巨躯冲撞碎壁", "Massive charge shatters walls"),
        "trample_step": ("巨足踏裂表土", "Titan foot cracks the topsoil"),
        "impact_crater": ("重躯坠地崩裂", "Heavy body craters the ground"),
        "meteor_impact": ("蚀星星烬陨爆", "Star-cinder meteor detonates"),
        "meteor_fall": ("陨星破空坠啸", "Meteor whistles down from the sky"),
    }
    for i, (key, (length, sub_hz, sub_gain, bub_hz, bub_gain, wet, peak, target_rms, layers)) in enumerate(specs.items()):
        variants = []
        for variant in range(2):
            t = timeline(length)
            mix = np.zeros(len(t))
            for lname, seconds, gain, at, pitch, offset, cutoff, fi, fo in layers:
                wave = sfx_layers.clip(lname, seconds, pitch=pitch * (1.0 if variant == 0 else 1.075), offset=offset + variant * .11)
                if cutoff:
                    wave = sfx_layers.lowpass(wave, cutoff * (1.0 if variant == 0 else 1.08))
                wave = sfx_layers.fade(wave, fi, fo)
                mix = sfx_layers.place(mix, wave, at + (variant * .006), gain * (1.0 if variant == 0 else 0.96))
            mix = mix[:len(t)]
            if sub_gain > 0:
                # Tight sub-bass drop for ground-breaking weight.
                sub = np.sin(tau * (sub_hz * t - 1.35 * (1 - np.exp(-28 * t)))) * envelope(t, .003, length * .24)
                mix += sub * sub_gain
            if bub_gain > 0:
                rng = np.random.default_rng(4400 + i * 17 + variant)
                for b in range(round(length * 14)):
                    start = rng.uniform(.02, length * .45)
                    dt = np.maximum(0, t - start)
                    pop = np.sin(tau * (dt * rng.uniform(bub_hz, bub_hz * 2.4) + dt**2 * 900)) * envelope(dt, .002, .022)
                    mix += bub_gain * pop
            # Air tail riser for the falling meteor cue.
            if key == "meteor_fall":
                sweep = np.sin(tau * (70 * t + 38 * t**2)) * np.clip(t / length, 0, 1) ** 1.8 * np.exp(-np.maximum(0, t - length * .82) / .07)
                mix += .55 * sweep
            wave = np.tanh(mix * 1.05)
            wet_wave = reverb(wave, 6200 + i * 13 + variant, .55 if key != "meteor_impact" else .85)
            combined = .88 * wave + wet * wet_wave[:len(wave)]
            variants.append(fade_edges(combined, .003, min(.18, length * .12)))
        zh, en = labels[key]
        yield key, variants, zh, en, peak, target_rms


def pride_cues():
    theme = sfx_themes.PRIDE
    for i, (key, hz, length, delay, air, zh, en) in enumerate((
            ("verdict", 438, .96, .09, .48, "御令斩落", "Imperial verdict falls"),
            ("step", 724, .71, .21, .84, "凌空掠过", "A sovereign steps through air"),
            ("edict", 302, 1.32, .18, .24, "敕令唤醒印记", "An edict stirs the marks"),
            ("throne", 164, 2.1, .42, .35, "蚀日王座升起", "The eclipse throne rises"),
            ("finale", 115, 1.54, .04, .71, "王座崩解，清算降临", "The throne shatters in judgment"),
            ("cap", 233, .59, .01, .13, "轻蔑截断重击", "Contempt arrests a blow"),
            ("witness", 852, .88, .06, .08, "逝者余响消散", "A passing echo fades"),
            ("blade", 524, .77, .13, .65, "苍白剑压破空", "A pale blade tears the air"))):
        t = timeline(length)
        u = np.maximum(0, t-delay)
        ring = additive(u, hz, theme["bell"]) + .4*additive(np.maximum(0,u-length*.18), hz*1.498, theme["bell"])
        rush = filtered_noise(t, 650, 7500, 874+i)*envelope(t, delay*.6, length*.13)
        yield key, ring + air*rush + .65*additive(t, 56+hz*.11, theme["impact"]), zh, en


def lust_cues():
    pluck = sfx_themes.lust_pizzicato
    gliss = sfx_themes.lust_gliss
    lash = sfx_themes.lust_lash

    t = timeline(.47)
    yield "mark", pluck(t, 294), "魅印落下，琴弦轻弹", "A string plucks as a charm takes hold"
    t = timeline(.55)
    wave = pluck(t, 147) + .72*gliss(t, 330, .023, .096, 5)
    yield "transfer", wave, "绯丝传递痛楚", "Crimson threads carry pain"
    t = timeline(.71)
    wave = gliss(t, 261, 0, -.12, 6) + .76*lash(t, .12, 2801) + pluck(t, 92, .135)
    yield "backlash", wave, "荆棘反噬", "Thorns lash back"
    t = timeline(1.2)
    wave = pluck(t, 123) + gliss(t, 185, .04, -.38, 9) + .9*pluck(t, 73, .43)
    yield "death", wave, "魅印消逝，琴声低回", "A charm fades with a low pluck"

    t = timeline(1.08)
    wave = lash(t, .105, 2803) + .8*lash(t, .215, 2805) + .8*gliss(t, 370, .12, .23, 8)
    yield "kiss", wave + pluck(t, 98, .22), "噬心棘吻绽裂", "Thorn Kiss bursts"
    t = timeline(.93)
    wave = gliss(t, 330, 0, .16, 8) + .67*gliss(t, 330, .175, -.18, 8)
    yield "step", wave + .75*pluck(t, 220, .34), "牵丝换步，琴音回旋", "Harp strings ripple with Silk Step"
    t = timeline(1.24)
    wave = pluck(t, 110) + .85*pluck(t, 82, .14) + lash(t, .285, 2807)
    yield "vow", wave + gliss(t, 220, .28, .34, 9), "荆棘誓约缔结", "A Thorn Vow is sealed"

    t = timeline(2.12)
    wave = pluck(t, 73) + .84*pluck(t, 110, .29) + gliss(t, 220, .055, .78, 12)
    wave += .77*gliss(t, 333, .53, .57, 10) + .95*pluck(t, 147, 1.11)
    yield "theater", wave, "猩红剧场开幕", "The Crimson Theater opens"
    t = timeline(2.04)
    wave = gliss(t, 247, 0, -.44, 12) + pluck(t, 73, .46)
    for i, at in enumerate((.12, .27, .38, .46)):
        wave += (.43+.22*i)*lash(t, at, 2809+2*i)
    wave += gliss(t, 294, .46, .32, 10) + .8*pluck(t, 98, .79)
    yield "finale", wave, "猩红剧场谢幕，荆棘齐裂", "Thorns snap at the final curtain"
    t = timeline(.59)
    yield "whip", lash(t, .105, 2817) + .67*pluck(t, 147, .11), "棘鞭破空", "A thorn whip cracks"
    t = timeline(1.37)
    wave = pluck(t, 98) + .96*pluck(t, 98, .16) + gliss(t, 294, .16, -.28, 10)
    yield "oath", wave + 1.1*lash(t, .45, 2819), "替死之誓生效，绯丝断裂", "Crimson threads snap to spare a life"


def firmament_cues():
    theme = sfx_themes.FIRMAMENT
    bed = sfx_themes.ambient_bed(32, 4810, (42,122), (180,610), (850,3800,.37),
                                 [(61.74,.48),(92.5,.34),(185,.18),(370,.08)], 5.2)
    yield "firmament_ambient", bed, "云海翻涌，锁链低鸣", "Chains hum above rolling clouds", .55, .076
    t = timeline(3.6)
    yield "firmament_ambient_addition", [reverb(additive(t,hz,theme["marble"]),4811+i,2.2)
            for i,hz in enumerate((185,277))], "断柱传来回响", "Broken pillars echo"
    for i,(key,hz,seconds,shift,zh,en) in enumerate((
            ("open",123,2.1,2,"天穹门开启","Firmament Portal opens"),
            ("travel",370,1.8,-.7,"穿越天穹门","Firmament Portal transports"),
            ("guide",740,.94,.12,"倒悬之钥鸣响","Inverted Key chimes"),
            ("seal",247,1.5,.5,"王权诏印共鸣","Sovereign Seals resonate"),
            ("charge",110,1.2,2.4,"无面近卫举戟","Praetorian raises its halberd"),
            ("cleave",98,.78,-.65,"白玉戟重劈","Marble halberd strikes"),
            ("stun",196,1.25,-.53,"无面近卫失衡","Praetorian staggers"),
            ("chant",330,1,.68,"颂冠圣咏者吟唱","Crown Cantor chants"),
            ("ray",988,.58,-.69,"苍白射线穿空","Pale ray sears the air"),
            ("burst",82,1.76,-.77,"圣咏者碎冠自爆","Cantor detonates"))):
        t = timeline(seconds)
        u = t/seconds
        rise = key in ("chant","charge")
        body = np.sin(2*np.pi*hz*t*(1+.5*shift*u)) * ((.16+u**2) if rise else np.exp(-5*u))
        wave = body + additive(t,hz*2,theme["air" if rise else "marble"])
        if key in ("cleave","burst","ray","travel"):
            wave += .26*np.random.default_rng(4820+i).normal(size=len(t))*np.exp(-12*u)
        yield "firmament_"+key, wave*np.minimum(1,t/.006)*np.minimum(1,(seconds-t)/.04), zh,en


def garden_cues():
    theme = sfx_themes.GARDEN
    pluck = partial(sfx_themes.lust_pizzicato, theme=theme)
    gliss = partial(sfx_themes.lust_gliss, theme=theme)

    def lash(t, at, seed):
        # Near-immediate cracks have a pre-swish; soften its leading edge.
        return sfx_themes.lust_lash(t, at, seed, theme=theme) * np.minimum(1, t/.004)

    # Diffuse petal rustle over low string modes. Let the courtyard echoes
    # of the last glissando reach across the seam, without fading the wind.
    bed = sfx_themes.ambient_bed(32, 2900, (53, 144), (172, 534), (770, 2600, .26),
                                 [(73.42, .41), (110, .33), (146.83, .21), (220, .13), (293.66, .09)], 4.6)
    strings = np.zeros_like(bed)
    t = timeline(2.5)
    for at, hz, span, pan in ((3.4, 294, .62, (.60, 1)), (11.1, 220, -.81, (1, .51)),
                              (22.2, 330, .52, (.71, 1)), (29.4, 147, -.91, (1, .68))):
        wave = gliss(t, hz, 0, span, 6) + .56*pluck(t, hz/2, abs(span))
        start = round(at*RATE)
        strings[start:start+len(t)] += (wave * np.clip((2.5-t)*3, 0, 1))[:, None] * pan
    bed += 1.65*circular_reverb(strings, 2910, 4.2, .68)
    yield "garden_ambient", bed, "残香花苑：风过花丛，琴弦轻颤", "Wind stirs petals and harp strings", .55, .076

    t = timeline(3.4)
    high = gliss(t, 330, .07, .75, 9) + .62*gliss(t, 220, .86, -.66, 6)
    low = pluck(t, 98) + .77*pluck(t, 147, .58) + .74*gliss(t, 185, .62, -.89, 8)
    yield "garden_ambient_addition", [reverb(high, 2911, 2.1), reverb(low, 2912, 2.3)], \
        "花丛深处传来弦音", "Strings echo among the roses"

    t = timeline(2.3)
    bloom = pluck(t, 73) + .72*lash(t, .17, 2913) + gliss(t, 147, .18, .68, 12)
    bloom += .65*gliss(t, 294, .52, .51, 9) + .84*pluck(t, 110, 1.05)
    yield "garden_open", reverb(bloom, 2915, 1.1), "花苑门绽开", "The Garden Portal blooms open"

    t = timeline(1.7)
    veil = gliss(t, 220, 0, -.48, 11) + pluck(t, 82, .46) + gliss(t, 247, .48, .27, 8)
    veil += 1.6*filtered_noise(t, 120, 1700, 2916) * np.exp(-((t-.43)/.19)**2)
    yield "garden_travel", reverb(veil, 2917, .91), "穿过花苑门", "You pass through the Garden Portal"

    t = timeline(1.1)
    chime = gliss(t, 370, 0, .18, 5) + .6*pluck(t, 185, .19)
    yield "garden_guide", reverb(chime, 2918, .45), "花苑指引响起", "The garden guide chimes"
    seal = pluck(t, 123) + .85*pluck(t, 185, .13) + .63*lash(t, .14, 2919)
    yield "garden_seal", reverb(seal, 2921, .55), "誓约花印共鸣", "A Vow Seal resonates"

    # Sixteen ticks of tightening porcelain clicks, then three six-tick
    # dashes fired individually by the mob. No lead-in or overlapping tails.
    t = timeline(.8)
    tension = .64*pluck(t, 110) + gliss(t, 247, .03, .63, 10)
    for i, at in enumerate((.02, .31, .53, .68)):
        tension += (.63+.13*i)*additive(np.maximum(t-at, 0), 660+92*i, theme["porcelain"])
    yield "garden_dancer_charge", tension, "瓷面舞偶绷紧丝线", "A Porcelain Dancer draws its strings taut"
    t = timeline(.3)
    dash = lash(t, .076, 2922) + .47*additive(np.maximum(t-.074, 0), 870, theme["porcelain"])
    yield "garden_dancer_dash", dash, "瓷面舞偶突刺", "A Porcelain Dancer lunges"
    t = timeline(1.45)
    fall = pluck(t, 73) + .67*gliss(t, 247, 0, -.33, 7)
    for at, hz, gain in ((0, 1047, 1.2), (.11, 740, .87), (.27, 494, .73), (.49, 330, .61)):
        fall += gain*additive(np.maximum(t-at, 0), hz, theme["porcelain"])
    yield "garden_dancer_stun", reverb(fall, 2924, .55), "瓷面舞偶瘫倒", "A Porcelain Dancer collapses"

    # The siren winds down rather than up; the crack belongs to the shot.
    t = timeline(1.2)
    call = gliss(t, 330, 0, -.87, 12) + .73*gliss(t, 220, .36, -.69, 9)
    call += pluck(t, 147) + .82*pluck(t, 110, .58) + pluck(t, 82, 1.01)
    yield "garden_siren_cast", call, "棘冠花妖吟唱", "A Thorn Siren chants"
    t = timeline(.52)
    shot = .88*lash(t, .065, 2925) + gliss(t, 392, .02, .085, 5)
    yield "garden_siren_shot", shot, "棘冠花妖射出迷香弹", "A Thorn Siren fires a Perfume Bolt"
    t = timeline(.96)
    bind = lash(t, .08, 2927) + .84*lash(t, .24, 2929) + 1.1*pluck(t, 98, .24)
    yield "garden_snare", reverb(bind, 2931, .28), "荆棘缠身", "Thorns tighten around their prey"
    t = timeline(.8)
    cut = gliss(t, 294, 0, -.12, 7) * np.clip((.19-t)*40, 0, 1)
    cut += lash(t, .18, 2932) + .82*pluck(t, 73, .19)
    yield "garden_interrupt", cut, "棘冠花妖的吟唱中断", "A Thorn Siren’s chant breaks off"


def lucifer_cues():
    # Gilt bells over a detuned brass fundamental. Each attack has its own transient pattern.
    family = sfx_themes.LUCIFER
    cues = [
        ('summon', 2.7, 82, (0,.32,.83,1.4), '倒悬之王降临', 'The Inverted King descends'),
        ('mirrors', 1.5, 488, (0,.43), '两枚镜冠浮现', 'Twin mirror crowns appear'),
        ('break', .78, 790, (0,.032,.075,.13), '王庭机关碎裂', 'A royal device shatters'),
        ('absorb', 1.8, 69, (0,.16,.55), '王威震退众人', 'Royal pressure erupts'),
        ('cores', 2, 253, (0,.38,.76), '三根罪柱点亮', 'Three sin pillars ignite'),
        ('skyfall', 1.5, 53, (0,.1,.22,.42), '天穹坠落', 'The firmament falls'),
        ('stagger', 1.35, 185, (0,.21,.52), '王冠崩裂', 'The king staggers'),
        ('sweep', 3, 101, (.04,1.04,2.04), '王权横斩三连', 'Three royal sweeps'),
        ('imbalance', 2.5, 337, (0,.42,.98,1.7), '王冠失衡', 'The crown wavers'),
        ('judgment', 1.5, 123, (0,.42,.76,1,1.18,1.31), '终焉裁决将至', 'Final judgment approaches'),
        ('phase', 1.8, 157, (0,.2,.64), '路西法颁下敕令', 'Lucifer issues a decree'),
        ('death', 3.3, 94, (0,.17,.58,1.24,1.89), '倒悬之王陨落', 'The Inverted King falls'),
    ]
    for i, (key, seconds, root, hits, zh, en) in enumerate(cues):
        t = timeline(seconds)
        wave = np.zeros_like(t)
        for j, at in enumerate(hits):
            u = np.maximum(0,t-at)
            hz = root * (1.13 if key in ('judgment','cores','phase') else .87)**j
            wave += additive(u,hz,family['brass']) + .64*additive(u,hz*2.4,family['bell'])
            air = filtered_noise(t, 250+i*33, 7400, 6100+i*10+j)
            wave += air * envelope(u,.003,.12)
            if key == 'sweep':
                wave += air * np.exp(-((u-.81)/.095)**2)*1.8
        wet = reverb(wave, 6300+i, .55)[:len(t)]
        yield 'lucifer_'+key, wet*np.minimum(1,(seconds-t)/.06), zh, en


def asmodeus_cues():
    theme = sfx_themes.ASMODEUS
    pluck = partial(sfx_themes.lust_pizzicato, theme=theme)
    gliss = partial(sfx_themes.lust_gliss, theme=theme)

    def lash(t, at, seed):
        return sfx_themes.lust_lash(t, at, seed, theme=theme) * np.minimum(1, t/.004)

    def china(t, at, hz):
        return additive(np.maximum(t-at, 0), hz, theme["porcelain"])

    # Three beats introduce the D–A–F figure. The last stroke opens the stage.
    t = timeline(2.3)
    call = pluck(t, 73.42) + pluck(t, 110, .4) + pluck(t, 174.61, .8)
    call += gliss(t, 146.83, .04, .77, 12) + .87*lash(t, .8, 3100)
    call += .66*gliss(t, 293.66, .82, -.58, 8) + pluck(t, 73.42, 1.43)
    yield "asmodeus_summon", reverb(call, 3102, 1.1), "绯棘之主阿斯蒙蒂斯登场", "Asmodeus, Lord of Crimson Thorns, takes the stage"

    # Two dolls, then three censers. Use short calls rather than six-second
    # backing tracks: either challenge can be broken early by the party.
    t = timeline(1.36)
    pair = pluck(t, 110) + .69*gliss(t, 220, .02, .44, 7)
    for i, hz in enumerate((880, 1175)):
        at = .09 + .41*i
        pair += china(t, at, hz) + .57*china(t, at+.043, hz*.72) + .55*lash(t, at, 3103+2*i)
    yield "asmodeus_decoys", reverb(pair, 3107, .44), "红丝绷紧，替身瓷偶现身", "Red threads tighten as porcelain decoys appear"

    t = timeline(.68)
    shards = lash(t, .045, 3108) + .74*pluck(t, 147)
    for at, hz, gain in ((0, 1245, 1.2), (.034, 1568, .8), (.09, 988, .71), (.18, 554, .51)):
        shards += gain*china(t, at, hz)
    yield "asmodeus_break", shards, "绯丝崩断，机关碎裂", "Crimson threads snap as a prop shatters"

    t = timeline(1.52)
    pull = gliss(t, 294, 0, -.6, 11) + gliss(t, 147, .19, -.41, 8)
    pull += 1.5*filtered_noise(t, 92, 1300, 3110) * np.exp(-((t-.51)/.18)**2)
    pull += lash(t, .62, 3111) + 1.4*pluck(t, 73.42, .62)
    yield "asmodeus_absorb", reverb(pull, 3113, .55), "阿斯蒙蒂斯收回替身瓷偶", "Asmodeus reels in the decoys"

    t = timeline(1.81)
    lamps = gliss(t, 293.66, 0, .85, 12)
    for i, hz in enumerate((73.42, 110, 174.61)):
        lamps += pluck(t, hz, i*.42) + .82*china(t, i*.42, hz*6)
    yield "asmodeus_censers", reverb(lamps, 3114, .71), "绯香灯柱点燃，圆舞曲响起", "Scent Censers flare as the waltz begins"

    t = timeline(1.5)
    sweep = pluck(t, 73.42) + gliss(t, 220, .06, -.67, 11)
    for i, at in enumerate((.042, .18, .37, .53, .64)):
        sweep += (.78+.09*i)*lash(t, at, 3115+2*i)
    yield "asmodeus_curtain", reverb(sweep, 3125, .48)[:len(t)], "荆棘谢幕，棘丛横扫剧场", "The Thorn Curtain sweeps the stage"

    t = timeline(1.56)
    fall = china(t, 0, 1175) + gliss(t, 294, .01, -.27, 8)
    fall += pluck(t, 174.61, .08) + pluck(t, 110, .32) + 1.2*pluck(t, 73.42, .63)
    yield "asmodeus_stagger", reverb(fall, 3126, .76), "阿斯蒙蒂斯踉跄倒地", "Asmodeus staggers and falls"

    # One server cue for all three lunges. Wind up for 15 ticks, then crack
    # at the start of ticks 16, 36 and 56. Never carry the tail into the bow.
    t = timeline(3)
    dance = np.zeros_like(t)
    for i, hz in enumerate((73.42, 110, 174.61)):
        dance += pluck(t, hz, i) + (.56+.1*i)*gliss(t, 293.66, i+.18, .49, 7+i)
        dance += (1+.12*i)*lash(t, i+.75, 3127+2*i)
    yield "asmodeus_waltz", dance, "阿斯蒙蒂斯踏着舞步连刺", "Asmodeus lunges in waltz time"

    # The shrinking ring spans two distinct actions: 50 ticks of bow and
    # 30 ticks of gathering thorns. Accelerate the low pulse across the cut.
    t = timeline(2.5)
    bow = gliss(t, 220, 0, -.66, 10) + .64*gliss(t, 147, .37, -.43, 6)
    for at, hz in ((0, 174.61), (.76, 110), (1.43, 73.42), (2, 73.42)):
        bow += pluck(t, hz, at)
    yield "asmodeus_bow", reverb(bow, 3133, .64)[:len(t)], "阿斯蒙蒂斯力竭鞠躬", "Asmodeus bows in exhaustion"

    t = timeline(1.5)
    bind = gliss(t, 146.83, 0, 1.39, 12) + gliss(t, 293.66, .63, .78, 10)
    for i, at in enumerate((0, .42, .77, 1.05, 1.26, 1.41)):
        bind += pluck(t, 73.42, at) + (.35+.16*i)*lash(t, at+.048, 3134+2*i)
    yield "asmodeus_strangle", bind, "荆棘收紧，绞杀将至", "The thorns tighten for the kill"

    t = timeline(1.82)
    turn = pluck(t, 73.42) + .88*pluck(t, 69.30, .21) + pluck(t, 146.83, .42)
    turn += gliss(t, 294, 0, -.21, 8) + gliss(t, 294, .22, .46, 11) + lash(t, .68, 3146)
    yield "asmodeus_phase", reverb(turn, 3148, .67), "阿斯蒙蒂斯奏响下一幕", "Asmodeus opens the next act"

    # Invert the entrance; the strings break at the end of the death pose.
    t = timeline(2.36)
    last = pluck(t, 174.61) + pluck(t, 110, .4) + pluck(t, 73.42, .8)
    last += gliss(t, 147, .02, -.89, 12) + .93*lash(t, .95, 3149)
    last += .56*china(t, .98, 1175) + .31*china(t, 1.16, 587)
    yield "asmodeus_death", reverb(last, 3151, 1.45), "琴弦断绝，阿斯蒙蒂斯殒命", "The last string snaps as Asmodeus dies"


def sloth_cues():
    swing = sfx_themes.sloth_pendulum
    chimes = sfx_themes.sloth_chimes
    wind = sfx_themes.sloth_spring
    press = sfx_themes.sloth_pressure
    rumble = sfx_themes.sloth_rumble

    t = timeline(1.24)
    yield 'stance', swing(t, 94, .56, 2) + .55*wind(t, .33, 5), '沉钟起摆', 'A heavy pendulum starts swinging'
    t = timeline(1.52)
    wave = wind(t, .42, 8) + chimes(t, ((.43, 476), (.68, 714)))
    yield 'full', wave, '发条绷紧，风铃轻响', 'A spring winds tight and chimes ring'
    t = timeline(.65)
    yield 'refund', wind(t, .17, 4) + .67*swing(t, 146, .19, 2), '发条回弹', 'A spring snaps back'

    t = timeline(1.05)
    yield 'slump', swing(t, 86, .36, 2) + .75*press(t, 61, 2301), '钟摆沉坠', 'A pendulum sinks'
    t = timeline(1.4)
    yield 'crush', press(t, 49, 2302) + 1.7*rumble(t, 2303), '重压轰然落下', 'Crushing weight crashes down'
    t = timeline(.74)
    wave = filtered_noise(t, 95, 1800, 2304) * envelope(t, .045, .11)
    yield 'blink', 2*wave + wind(t, .12, 3) + .6*chimes(t, ((.14, 822),)), '一瞬跳摆', 'The pendulum skips a beat'

    t = timeline(1.95)
    air = filtered_noise(t, 130, 1400, 2305) * envelope(t, .2, .64)
    yield 'mist', 2*air + chimes(t, ((0, 537), (.48, 416), (.91, 362))), '雾中风铃渐远', 'Wind chimes fade into mist'
    t = timeline(1.62)
    wave = rumble(t, 2306) + .62*chimes(t, ((0, 327), (.39, 334)))
    yield 'veil', wave, '低鸣织成帷幕', 'A humming veil settles'
    t = timeline(.98)
    wave = wind(t, .14, 4) + press(np.maximum(t - .15, 0), 79, 2307)
    yield 'counter', wave, '发条反震', 'Clockwork recoils'

    t = timeline(2.52)
    wave = swing(t, 72, .81, 3) + .52*chimes(t, ((.19, 385), (1.05, 288))) + rumble(t, 2308)
    yield 'slumber', wave, '钟摆渐息，万物沉眠', 'The pendulum slows into slumber'
    t = timeline(2.84)
    wave = wind(t, .53, 9) + swing(t, 82, .49, 2) + press(np.maximum(t - .57, 0), 43, 2309)
    wave += 2.1*rumble(t, 2310) + .85*chimes(t, ((.6, 220), (1.26, 329)))
    yield 'finale', wave, '终钟轰鸣，时摆骤停', 'The last bell thunders and the pendulum stops'
    t = timeline(.86)
    yield 'mark', swing(t, 121, .24, 2) + .67*chimes(t, ((.02, 615),)), '懒惰印记轻鸣', 'The Sloth mark chimes'
    t = timeline(1.55)
    wave = wind(t, .62, 8) + .42*chimes(t, ((.1, 392), (.72, 523), (1.16, 659)))
    yield 'bow_draw', wave, '停摆长弓绷紧，霜粉轻响', 'The Stasis Longbow draws taut with a frosty chime'
    t = timeline(.8)
    wave = wind(t, .13, 3) + .74*chimes(t, ((.01, 440), (.09, 660)))
    yield 'bow_loose', wave, '凝滞箭离弦', 'A stasis arrow leaves the string'
    t = timeline(1.8)
    wave = swing(t, 96, .3, 3) + .5*chimes(t, ((0, 330), (.18, 495), (.36, 660), (.54, 880)))
    wave += .8*rumble(t, 2311)
    yield 'bow_volley', wave, '六弦齐振，钟声收束', 'Six stasis arrows loose in a resonant volley'
    t = timeline(.72)
    wave = 2*filtered_noise(t, 700, 5200, 2312) * envelope(t, .004, .12)
    wave += .58*chimes(t, ((.01, 720),))
    yield 'bow_hit', wave, '凝滞箭触散成霜粉', 'A stasis arrow bursts into white powder'


def slumber_cues():
    tick = sfx_themes.slumber_tick
    tubes = sfx_themes.slumber_tubes
    bubbles = sfx_themes.slumber_bubbles
    spring = sfx_themes.sloth_spring

    bed = sfx_themes.ambient_bed(32, 2610, (41, 102), (105, 269), (410, 1330, .23),
                                 [(55, .60), (82.4, .36), (165, .18), (247, .09)], 4.7)
    # Sixteen alternating stops, with the room response wrapping through the loop seam.
    t = timeline(1)
    stops = [tick(t, side) * np.minimum(1, (1-t)*12) for side in (0, 1)]
    clock = np.zeros_like(bed)
    for beat in range(16):
        start = (2*beat + 1)*RATE
        pan = (1, .73) if beat % 2 == 0 else (.73, 1)
        clock[start:start+RATE] = stops[beat % 2][:, None] * pan
    bed += 3.1*circular_reverb(clock, 2620, 3.2, .27)
    yield "slumber_ambient", bed, "沉眠钟域：钟摆低鸣", "A deep pendulum ticks", .55, .076

    t = timeline(4.8)
    distant = tubes(t, ((0, 225), (.86, 172), (1.97, 143)))
    drifting = tubes(t, ((.11, 191), (1.53, 131))) + .54*bubbles(t, ((.62, 264, 1), (.78, 350, .61)))
    yield "slumber_ambient_addition", [reverb(distant, 2621, 1.8), reverb(drifting, 2622, 2)], \
        "远处风铃缓缓低鸣", "Distant wind chimes ring slowly"

    t = timeline(1.55)
    mist = filtered_noise(t, 135, 1190, 2623) * envelope(t, .12, .39)
    mist += .21*bubbles(t, ((.08, 182, .83), (.25, 236, .57), (.57, 305, .4)))
    yield "slumber_cloud", reverb(mist, 2624, .55), "眠云轻涌", "Dream clouds billow"

    t = timeline(1.62)
    rise = np.sin(tau*(81*t + 96*t**2)) * envelope(t, .085, .35)
    rise += .47*tubes(t, ((.08, 222), (.51, 332))) + .35*spring(t, .36, 5)
    yield "slumber_lift", reverb(rise, 2625, .68), "升腾云托举", "A cloud lift rises"

    t = timeline(1.54)
    winding = spring(t, .93, 12) + tick(np.maximum(t - .98, 0), 0)
    winding += .32*np.sin(tau*(97*t + 63*t**2)) * np.sin(np.pi*np.minimum(t/.98, 1))**2
    yield "slumber_keeper_wind", reverb(winding, 2626, .36), "守梦人拧紧发条", "The keeper winds a spring"

    t = timeline(1.82)
    impact = sfx_themes.sloth_pressure(t, 54, 2627) + .83*tick(t, 1) + .57*tubes(t, ((.03, 113),))
    yield "slumber_keeper_slam", reverb(impact, 2628, .78), "守梦人重砸地面", "The keeper slams the ground"

    t = timeline(1.47)
    snap = filtered_noise(t, 560, 6100, 2629) * envelope(t, .002, .073)
    snap += spring(t, .47, 8) + .55*tubes(t, ((.03, 443), (.17, 268), (.38, 157)))
    yield "slumber_keeper_break", reverb(snap, 2630, .56), "守梦人的发条崩断", "The keeper's spring snaps"

    t = timeline(1.65)
    weave = bubbles(t, ((.02, 165, .56), (.19, 228, .74), (.33, 282, .91), (.44, 349, 1)))
    weave += .49*tubes(t, ((.17, 296), (.46, 303)))
    yield "slumber_weaver_cast", reverb(weave, 2631, .77), "织梦者凝聚梦泡", "The weaver conjures dream bubbles"

    t = timeline(.52)
    pop = bubbles(t, ((0, 278, 1), (.078, 492, .36)))
    pop += .67*filtered_noise(t, 970, 5100, 2632) * envelope(t, .001, .022)
    yield "slumber_bubble_pop", reverb(pop, 2633, .26), "梦泡破裂", "A dream bubble pops"

    t = timeline(2.95)
    toll = tick(t, 0) + .82*tick(np.maximum(t - .68, 0), 1)
    toll += tubes(t, ((.04, 110), (.38, 221), (.72, 165))) + .83*sfx_themes.sloth_rumble(t, 2634)
    yield "slumber_resonance", reverb(toll, 2635, 1.1), "沉眠之钟共鸣", "The slumber bell resonates"


def belphegor_cues():
    def room(wave, seed, tail):
        return reverb(sfx_layers.fade(wave, .001, .085), seed, tail)

    swing = sfx_themes.belphegor_pendulum
    tubes = sfx_themes.slumber_tubes
    press = sfx_themes.sloth_pressure
    cutoff = sfx_themes.BELPHEGOR["pressure_cutoff"]

    t = timeline(3.55)
    toll = swing(t, ((0, 1), (.81, .92), (1.62, .83)))
    toll += .68*tubes(t, ((.08, 131), (.9, 97), (1.7, 196))) + 1.4*sfx_themes.sloth_rumble(t, 2700)
    yield "belphegor_summon", room(toll, 2701, 1.45), "沉钟三响，魔王降临", "Three tolls herald Belphegor"

    t = timeline(1.48)
    plunge = np.sin(tau*(52*t - 16*np.exp(-6*t))) * envelope(t, .056, .28)
    plunge += press(np.maximum(t-.32, 0), 47, 2702) + .55*swing(t, ((0, 1),))
    yield "belphegor_press", room(sfx_layers.lowpass(plunge, cutoff), 2703, .46), "钟摆沉沉压下", "The pendulum bears down"

    t = timeline(1.44)
    foam = sfx_themes.slumber_bubbles(t, ((0, 129, 1), (.09, 317, .6), (.28, 183, .95),
                                         (.36, 380, .65), (.41, 234, .8), (.66, 460, .64)))
    foam += .34*tubes(t, ((.16, 491), (.57, 744)))
    yield "belphegor_bubbles", room(foam, 2704, .57), "成群梦泡涌出", "Dream bubbles swarm"

    t = timeline(2.4)
    snore = filtered_noise(t, 95, 770, 2705) * (1 + .68*np.sin(tau*23*t))
    snore = (3*snore + np.sin(tau*(78*t - 6*t**2))) * envelope(t, .17, .54)
    snore += .55*swing(t, ((0, 1), (1.03, .57))) + .24*tubes(t, ((.56, 216),))
    yield "belphegor_nap", room(snore, 2706, .69), "魔王打起鼾来", "Belphegor starts snoring"

    t = timeline(1.85)
    call = tubes(t, ((0, 397), (.12, 592), (.49, 467), (.6, 711)))
    call += .46*sfx_themes.sloth_spring(t, .42, 6)
    yield "belphegor_delegate", room(call, 2707, .74), "风铃呼唤代劳者", "Wind chimes call for help"

    t = timeline(1.26)
    crack = filtered_noise(t, 1130, 8400, 2708)*envelope(t, .001, .056)
    crack += .64*tubes(t, ((0, 860), (.063, 1172), (.14, 637), (.27, 431)))
    yield "belphegor_break", room(crack, 2709, .44), "梦境碎裂", "The dream shatters"

    t = timeline(1.6)
    alarm = swing(t, ((0, .7), (.27, .9), (.44, 1.2)))
    alarm += np.sin(tau*(96*t + 232*t**2)) * envelope(t, .21, .29)
    alarm += .8*tubes(t, ((.44, 317), (.45, 332)))
    yield "belphegor_wake", room(alarm, 2710, .69), "魔王惊醒", "Belphegor jolts awake"

    t = timeline(1.92)
    strikes = ((0, .55), (.45, .73), (.8, .91), (1.06, 1))
    weight = 1.9*sfx_themes.sloth_rumble(t, 2711) + swing(t, strikes)
    weight += .61*np.sin(tau*84*t)*envelope(t, .35, .63)
    weight += .64*sfx_themes.sloth_chimes(t, strikes=[(at, 184) for at, _ in strikes])
    weight = sfx_layers.lowpass(weight, cutoff)
    yield "belphegor_pressure", room(weight, 2712, .54), "重压步步逼近", "Crushing pressure builds"

    t = timeline(1.83)
    slam = press(t, 42, 2713) + .67*press(np.maximum(t-.14, 0), 62, 2714)
    slam += 2.4*filtered_noise(t, 210, 3700, 2715)*envelope(t, .001, .06) + .47*tubes(t, ((.018, 146),))
    yield "belphegor_smash", room(slam, 2716, .88), "魔王重砸地面", "Belphegor smashes the ground"

    t = timeline(2.08)
    sigh = 3.6*filtered_noise(t, 230, 1600, 2717) * envelope(t, .068, .37)
    sigh += .57*tubes(t, ((0, 351), (.39, 263), (.95, 174)))
    yield "belphegor_exhausted", room(sigh, 2718, .61), "魔王力竭喘息", "Belphegor pants in exhaustion"

    t = timeline(1.8)
    roll = sfx_themes.belphegor_heave(t, 2719) + .6*swing(t, ((0, 1), (.36, .86)))
    roll += 1.23*press(np.maximum(t-1.11, 0), 49, 2720)
    yield "belphegor_roll", room(roll, 2721, .61), "魔王翻身，地面震颤", "The ground shakes as Belphegor rolls over"

    t = timeline(4.2)
    stop = swing(t, ((0, 1), (.59, .87), (1.47, .57), (2.76, .25)))
    stop += .78*tubes(t, ((0, 213), (.64, 158), (1.52, 99))) + 1.3*sfx_themes.sloth_rumble(t, 2722)
    yield "belphegor_death", room(stop, 2723, 1.56), "魔王殒命，钟摆停歇", "Belphegor dies and the pendulum stops"


def wrath_cues():
    """The same iron shell resonates above a damped double pulse and hot slag."""
    beat = sfx_themes.wrath_beat
    iron = sfx_themes.wrath_iron
    slag = sfx_themes.wrath_slag

    t = timeline(1.05)
    hollow = beat(t,63) + .57*beat(np.maximum(t-.236,0),49,.19)
    hollow += .24*iron(t,132,.162) + filtered_noise(t,80,540,811)*envelope(t,.02,.28)
    yield 'hollow',reverb(hollow,812,.46),'气血不足：心跳空响','Insufficient vitality: hollow heartbeat'

    for i,(name,zh,en,wind,root,weight) in enumerate((
        ('cleave','燃血重劈破空','Blood Cleave tears the air',.125,103,.94),
        ('arc','裂焰战斧划出熔弧','Cinder Greataxe sweeps',.22,277,.48),
        ('counter','铁砧反震','Anvil counter rings',.021,196,1.3),
        ('detonate','血烬引爆','Blood embers erupt',.045,73,1.8))):
        t = timeline(wind+1.02)
        u = np.maximum(0,t-wind)
        whoosh = filtered_noise(t,160,3600+500*i,820+i)*np.exp(-((t-.8*wind)/(.54*wind))**2)
        clang = iron(u,root,.26)+.5*iron(u,root*2.7,.21)
        impact = weight*beat(u,47+i*6,.21) + (2 if i==2 else 1)*clang
        burst = slag(u,830+i,.37)*(.95 if i==3 else .47)
        yield name,reverb(1.6*whoosh+impact+burst,840+i,.51),zh,en

    t = timeline(1.28)
    lift = np.sin(tau*(81*t+333*t**2))*envelope(t,.056,.17)
    wake = filtered_noise(t,110,3200,851)*envelope(t,.032,.24)
    yield 'leap',reverb(lift+1.7*wake+beat(t,72)+.38*slag(t,852,.27),853,.38), \
        '燃骨猛跃踏碎地面','Fissure Leap cracks the ground'

    t = timeline(1.66)
    throat = tau*(79*t-13*np.exp(-6*t)) + .61*np.sin(34*t)
    roar = sum(np.sin(n*throat)/n**.73 for n in range(1,9))*envelope(t,.075,.39)
    roar += 1.8*filtered_noise(t,165,1840,854)*envelope(t,.05,.33)
    yield 'roar',reverb(np.tanh(roar)+beat(t,53),855,.88),'血沸战吼震荡','Crimson Roar resounds'

    t = timeline(1.72)
    breath = filtered_noise(t,230,2600,856)*envelope(np.maximum(.32-t,0),.02,.12)
    peal = sum(iron(np.maximum(0,t-.27-.068*i),f,.38) for i,f in enumerate((220,330,440,880)))
    yield 'ember',reverb(beat(t,54)+2*breath+peal+.43*slag(t,857,.58),858,.82), \
        '不屈余烬：炉心复燃','Undying Ember rekindles'

    t = timeline(3.21)
    pulse = sum(beat(np.maximum(t-at,0),52+5*i,.24) for i,at in enumerate((0,.23,.7,.87,1.12)))
    choir = sum(iron(np.maximum(0,t-.09*i),hz,.83) for i,hz in enumerate((55,82.4,110,164.8,220,329.6)))
    surge = filtered_noise(t,120,4900,860)*envelope(t,.4,.48)
    yield 'incarnate',reverb(np.tanh(.78*choir+pulse+1.8*surge)+.45*slag(t,861,1.26),862,1.15), \
        '烬灭化身降临','Cataclysm Incarnate awakens'


def rift_cues():
    """A minor-sixth gate, particulate wind, breath formants and damped plate modes."""
    metal = sfx_themes.rift_metal
    rush = sfx_themes.rift_rush

    t=timeline(3.45)
    rise=np.sin(tau*(52*t+59*t*t))*envelope(t,.38,.54)
    tone=metal(t,164.81)+.67*metal(np.maximum(t-.24,0),261.63)
    bloom=additive(np.maximum(t-.46,0),82.41, sfx_themes.RIFT["bloom_partials"])
    yield "portal_open",reverb(tone+rise+bloom+rush(t,.36,280,195,5300,.08,.26),281,1.4),"倒影裂隙开启","Mirror gate opens"
    t=timeline(1.58)
    fall=np.sin(tau*(65*t-24*np.exp(-10*t)))*envelope(t,.048,.36)
    slip=rush(t,0,290,90,4200,.11,.16)+rush(t,.21,291,80,1200,.01,.2)
    yield "portal_travel",reverb(fall+2*slip+.36*metal(np.maximum(t-.28,0),988),295,.82),"穿行镜界","Crossing the Rift"
    for i,(action,duration,zh,en) in enumerate((
        ("idle",2.17,"空壳潜行者：低语","Hollow Stalker whispers"),
        ("attack",.65,"空壳潜行者：裂爪","Hollow Stalker slashes"),
        ("hurt",.63,"空壳潜行者：嘶鸣","Hollow Stalker recoils"),
        ("death",1.86,"空壳潜行者：消散","Hollow Stalker dissolves"))):
        t=timeline(duration)
        phase=tau*((137+57*i)*t-(12+18*i)*t*t+.06*np.sin(38*t))
        voice=np.sin(phase)+.45*np.sin(2*phase)+.28*np.sin(4*phase)
        breath=rush(t,0,330+i,850,3900,.014,duration*.33)
        if i==0:
            dry=(breath+.083*voice*envelope(t,.07,.68))*(.61+.39*np.sin(23*t+2*np.cos(6*t)))
            dry+=.05*metal(np.maximum(t-.53,0),493.88)
        elif i==1:
            dry=sum(rush(t,j*.045,455+j,420,7500,.004,.048) for j in range(3))
            dry+=.48*metal(np.maximum(t-.105,0),1175)
        else:
            dry=voice*envelope(t,.006,duration*.22)+1.6*breath
            dry+=sum(.29*metal(np.maximum(t-j*.094,0),1330-140*j) for j in range(1 if i==2 else 6))
        yield "hollow_stalker_"+action,reverb(dry,360+i,.46+i*.14),zh,en
    for i,(action,notes,zh,en) in enumerate((
        ("idle",[(0,146),(.33,220)],"镜面卫士：甲片摩擦","Mirror Sentinel shifts"),
        ("hurt",[(0,349),(.047,587)],"镜面卫士：甲胄震颤","Mirror Sentinel rattles"),
        ("shield_bash",[(0,87),(.012,172),(.041,493)],"镜面卫士：盾击","Mirror Sentinel bashes"),
        ("halberd_sweep",[(.17,311),(.23,932)],"镜面卫士：长戟横扫","Mirror Sentinel sweeps"),
        ("death",[(0,130),(.15,195),(.39,98),(.59,65),(.71,392)],"镜面卫士：重甲崩解","Mirror Sentinel collapses"))):
        t=timeline(1.3+notes[-1][0])
        dry=0
        for j,(delay,hz) in enumerate(notes):
            dt=np.maximum(t-delay,0)
            dry+=metal(dt,hz)+rush(t,delay,420+i*5+j,620,9900,.001,.031)
            dry+=.74*np.sin(tau*(hz*.43*dt-1.7*np.exp(-45*dt)))*envelope(dt,.001,.098)
        if i in (0,3):
            dry+=rush(t,0,479+i,180,3800,.08,.19)*(3 if i==0 else 6)
        yield "mirror_sentinel_"+action,reverb(dry,380+i,.58),zh,en


def boss_cues():
    """A D–A–Eb glass signature, stretched backwards during retreat and falling apart on death."""
    glass = sfx_themes.boss_glass
    choir = sfx_themes.boss_choir
    crack = sfx_themes.boss_crack
    depth = sfx_themes.boss_depth

    t = timeline(3.55)
    tear = filtered_noise(t, 80, 2400, 500) * envelope(t,.17,.46)
    fall = np.sin(tau*(48*t - 37*np.exp(-3.8*t))) * envelope(t,.13,.54)
    dt = np.maximum(t-.33,0)
    bells = sum(glass(np.maximum(dt-j*.055,0), hz) for j,hz in enumerate((587.33,880,1244.51,1174.66)))
    summon = 3*tear+.68*fall+depth(dt,46,.49)+choir(dt,73.416,1.03)+.54*bells+.76*crack(dt,503,.47)
    yield "summon", reverb(summon,504,1.64), "无面窃影：裂界降临", "Faceless Mimic tears the Rift open"

    t = timeline(.81)
    dt = np.maximum(t-.076,0)
    air = filtered_noise(t, 180, 6800, 511)*np.exp(-((t-.075)/.048)**2)
    edge = np.sin(tau*(1480*t-3480*t*t))*envelope(t,.042,.065)
    blade = 1.6*air + edge + depth(dt,77,.088) + .53*glass(dt,659.26) + .26*crack(dt,512,.18)
    yield "slash", reverb(blade,514,.45), "无面窃影：晶刃破空", "Shardblade cuts the air"

    t = timeline(2.8)
    fold = choir(np.maximum(.63-t,0),110,.3) + filtered_noise(t,340,6500,520)*envelope(np.maximum(.62-t,0),.04,.2)
    peal = sum(glass(np.maximum(t-.61-j*.16,0),f) for j,f in enumerate((440,587.33,622.25,880)))
    space = fold + .67*peal + choir(np.maximum(t-.61,0),73.416,.68)
    yield "mirror_retreat", reverb(space,521,1.26), "四面楚歌：魔镜升起", "Mirrors rise around the sanctum"

    t = timeline(3.5)
    progress = t/3.5
    phase = tau*(88*t + 29*t*t + 9*t**3)
    beat = .72+.28*np.cos(tau*(1.45*t + 1.63*t*t))
    pressure = np.sin(phase) + .5*np.sin(phase*1.51) + .25*np.sin(phase*3.008)
    pressure = pressure*beat*(.26+.74*progress) + .4*np.sin(phase*.5)
    pressure += filtered_noise(t, 260, 8200, 531)*progress**2 + .27*choir(t,55,2)
    pressure *= 1-np.exp(-t/.017)
    yield "collapse_charge", reverb(pressure,532,.54)[:len(t)], "镜界崩塌：急速蓄力", "Mirror Collapse builds"

    t = timeline(3.35)
    shock = filtered_noise(t, 72, 4500, 540)*envelope(t,.002,.33)
    dt = np.maximum(t-.118,0)
    impact = 2*depth(t,52,.54)+1.4*shock+crack(t,542,.69)+choir(dt,73.416,.8)+depth(dt,38,.69)
    yield "collapse_boom", reverb(np.tanh(impact*.96),543,1.7), "镜界崩塌：万镜俱碎", "Mirror Collapse detonates"

    t = timeline(1.68)
    wail = np.sin(tau*(146*t-33*np.exp(-6*t)))*envelope(t,.09,.35)
    breakage = crack(t,550,.38)+.81*wail+.66*glass(t,466.16)+depth(np.maximum(t-.24,0),68,.17)
    yield "stagger", reverb(breakage,551,.87), "无面窃影：镜甲崩解", "Faceless Mimic staggers"

    t = timeline(4.62)
    vapor = filtered_noise(t, 180, 7100, 560)*envelope(t,.18,.9)
    lament = sum(np.sin(tau*(hz*t - hz*.092*np.exp(-3*t)))*envelope(t,.046,1.16)
                 for hz in (73.416,110,146.83,155.56))
    shards = sum(glass(np.maximum(t-.25-j*.084*j,0),f)
                 for j,f in enumerate((1244.5,1174.66,880,587.33,440,293.66)))
    yield "death", reverb(.52*lament+shards+vapor+crack(t,562,.85),563,2), "无面窃影：妒火熄灭", "Envy fades into silence"


def treasury_cues():
    # Different striking weights and modal ratios for the brass scale and the vault door.
    brass = sfx_themes.TREASURY["brass_partials"]
    iron = sfx_themes.TREASURY["iron_partials"]
    t = timeline(1.6)
    chord = additive(t,392,iron) + .35*filtered_noise(t,800,4800,235)*envelope(t,.005,.17)
    for n,hz in enumerate((784,988,1175,1568)):
        chord += .55*additive(np.maximum(0,t-.048*(n+1)),hz,brass)
    yield 'resonance_envy_greed',reverb(chord,262,1.1),'劫富映影：金镜齐鸣','Gilded Envy rings out'
    for n,(name,zh,en,freq,notes,hiss) in enumerate((
        ('gilded_taxman_idle','镀金税吏：拨动算筹','Taxman counts debts',526,[(0,1),(.15,1.28),(.29,.85)],.17),
        ('gilded_taxman_cast','镀金税吏：征税','Taxman levies a toll',664,[(0,.75),(.17,1),(.35,1.5),(.49,2)],.54),
        ('gilded_taxman_hurt','镀金税吏：受伤','Taxman rattles',354,[(0,1),(.054,.78)],.71),
        ('gilded_taxman_death','镀金税吏：倒下','Taxman falls',413,[(0,1.4),(.13,1),(.36,.72),(.63,.42)],.41),
        ('vault_warden_idle','金库重卫：锁链晃动','Vault Warden shifts chains',143,[(0,.85),(.36,1.22)],.27),
        ('vault_warden_slam','金库重卫：重锤震库','Vault Warden slams its maul',74,[(0,1.52),(.34,1),(.43,.7)],1.23),
        ('vault_warden_lock','金库重卫：锁芯震响','Vault Warden lock cracks',428,[(0,.52),(.06,1.23),(.14,2.7)],.8),
        ('vault_warden_hurt','金库重卫：受伤','Vault Warden clangs',182,[(0,1),(.06,1.35)],.53),
        ('vault_warden_death','金库重卫：沉重倒地','Vault Warden crumbles',116,[(0,1),(.18,1.45),(.41,.82),(.65,.53),(.82,.6)],1.03))):
        t = timeline(notes[-1][0]+.92)
        heavy = n>=4
        noise = filtered_noise(t,120 if heavy else 800,3400 if heavy else 7900,389+n)
        cue = np.zeros_like(t)
        for delay,ratio in notes:
            u = np.maximum(0,t-delay)
            cue += additive(u,freq*ratio,iron if heavy else brass) + hiss*noise*envelope(u,.002,.079)
            if heavy: cue += .63*np.sin(tau*(49+ratio*46*np.exp(-u*19))*u)*envelope(u,.003,.21)
        yield name,reverb(cue,351+n,.88 if heavy else .52),zh,en


def sovereign_cues():
    # A double heartbeat under a rising, increasingly urgent escapement. Keep the final
    # reverb inside six seconds so the slam and the interruption can both cut it cleanly.
    t = timeline(6)
    u = t/6
    tick = (t*1.1 + .16*t*t) % 1
    beat = envelope(tick, .016, .115) + .61*envelope(np.maximum(0,tick-.28), .02, .08)
    pulse = beat * (np.sin(tau*64*t)+.4*np.sin(tau*91*t))
    gears = filtered_noise(t,640,5400,613)*envelope(tick,.003,.047)
    choir = sum(np.sin(tau*(f*t + 1.2*t**3) + .28*np.sin(30*t)) for f in (147,221,293))
    heart = (.64+u)*pulse+.35*gears+.14*choir*u**1.6+additive(t,369, sfx_themes.SOVEREIGN["heart_partials"])
    yield 'heart_open', reverb(heart,614,.78)[:len(t)], '玛门：心脏加速，合闸将至', 'Mammon’s heart races toward lockup'

    for i,(key,zh,en,notes,weight) in enumerate((
        ('summon','金秤鸣响','takes the scales',[(0,73),(.25,110),(.55,147),(.86,220)],.9),
        ('seize','锁链收紧','seizes wealth',[(0,318),(.1,245),(.21,183),(.3,92)],.45),
        ('lock_break','锁芯崩裂','loses the lock',[(0,275),(.032,774),(.09,1371),(.22,1650)],.3),
        ('snap_shut','胸甲合闸','snaps shut',[(0,76),(.053,112),(.107,52)],1.7),
        ('counter','反手横斩','counters',[(0,215),(.08,176),(.14,110)],.72),
        ('stagger','金心碎裂','staggers',[(0,781),(.13,562),(.25,371),(.51,82)],1),
        ('death','黄金王座崩塌','falls',[(0,184),(.35,147),(.72,110),(1.17,73),(1.8,55)],1.35))):
        t = timeline(notes[-1][0]+1.5)
        noise = filtered_noise(t, 225, 6200, 741+i)
        signal = np.zeros_like(t)
        for delay,hz in notes:
            x = np.maximum(0,t-delay)
            signal += sfx_themes.sovereign_tone(x, hz)
            signal += weight*np.sin(tau*(51*x-2*np.exp(-x*31)))*envelope(x,.004,.19)
            signal += noise*envelope(x,.002,.061)*(.84 if i in (2,3) else .36)
        if key == 'counter':
            signal += filtered_noise(t,90,1650,759)*np.exp(-((t-.12)/.09)**2)*1.6
        if key in ('summon','death'):
            signal += .37*np.sin(tau*54*t+3*np.sin(14*t))*envelope(t,.18,1.1)
        yield key,reverb(signal,761+i,1.4 if key=='death' else .73),'玛门：'+zh,'Mammon '+en


def fissure_cues():
    ring = sfx_themes.fissure_ring
    gurgle = sfx_themes.fissure_gurgle

    t=timeline(1.6)
    crack=filtered_noise(t,700,7800,901)*envelope(t,.006,.13)
    mirror=ring(t,846)+ring(np.maximum(t-.065,0),1280)+crack+1.6*np.sin(tau*71*t)*envelope(t,.02,.22)
    yield 'resonance_wrath_envy',reverb(mirror,902),'妒火焚镜：火焰折射','Jealous fire refracts'
    quench=filtered_noise(t,1400,8000,903)*envelope(t,.1,.38)
    yield 'resonance_wrath_greed',reverb(ring(t,245)+ring(np.maximum(t-.12,0),488)+quench,904),'熔金淬刃：金刃淬火','Molten edge hisses'
    for i,(name,span,hz,zh,en) in enumerate((
        ('idle',1.25,74,'沸血瘤蛭：背囊鼓动','Leech sac pulses'),
        ('spit',1.07,147,'沸血瘤蛭：喷吐脓血','Leech spits boiling blood'),
        ('hurt',.48,290,'沸血瘤蛭：湿鸣','Leech squelches'),
        ('rupture',1.19,53,'沸血瘤蛭：血囊爆裂','Blood sac ruptures'))):
        t=timeline(span)
        u=np.maximum(t-(.64 if i==1 else 0),0)
        pulse=np.sin(tau*hz*u*(1+.7*np.exp(-10*u)))*envelope(u,.008,.18)
        slime=gurgle(t,920+i,11+i*5)*envelope(t,.02,.5)
        spray=filtered_noise(t,230,5400,930+i)*envelope(u,.004,.12)
        yield 'blister_leech_'+name,reverb(slime+.48*pulse+(.12,1.4,.42,2.4)[i]*spray,940+i),zh,en
    for i,(name,span,hz,zh,en) in enumerate((
        ('idle',1.25,67,'裂颚骨獒：喉中低鸣','Maw Stalker growls'),
        ('pounce',.6,112,'裂颚骨獒：裂颚嘶吼','Split jaws roar'),
        ('hurt',.41,174,'裂颚骨獒：尖嚎','Maw Stalker yelps'),
        ('lock',1.05,87,'裂颚骨獒：双颚卡死','Jaws lock open'),
        ('death',1.56,98,'裂颚骨獒：炉息熄灭','Maw Stalker expires'))):
        t=timeline(span)
        throat=tau*hz*(t-.29*t*t/span)+.5*np.sin(tau*18*t)
        grit=filtered_noise(t,185,2400,950+i)
        howl=np.tanh(2*np.sin(throat)+np.sin(throat*2.7)+grit)*(.6+grit)*envelope(t,.03,span*.36)
        if i==3: howl=.3*howl+ring(t,370)+ring(np.maximum(t-.09,0),242)
        if i==1: howl+=filtered_noise(t,450,4300,961)*envelope(t,.04,.22)
        yield 'maw_stalker_'+name,reverb(howl,970+i,.43),zh,en


def moloch_cues():
    # Ten double beats, accelerating with the heart's animation. The warning has no reverb tail.
    t = timeline(6)
    phase = (5*t/6 + 6*(t/6)**2) % 1
    pump = envelope(phase,.018,.115) + .62*envelope(np.maximum(0,phase-.31),.013,.09)
    bellows = filtered_noise(t,80,900,1101)
    furnace = (.2 + t/9)*(.22*np.sin(tau*(53*t+1.6*t*t)) + bellows)
    beat = pump*(np.sin(tau*67*t)+.45*np.sin(tau*121*t)+bellows)
    yield 'umbilical_drain', reverb(furnace+beat,1102)[:len(t)], '摩洛克：开膛饮血，炉心加速', 'Moloch: furnace heartbeat quickens'
    for i,(name,span,hz,zh,en) in enumerate((
        ('summon',2.45,69,'破炉怒吼','roars from the forge'),
        ('self_flay',1.45,130,'撕开沸肉','rips open its flesh'),
        ('anvil_smash',1.1,170,'铁砧砸地','slams its anvil'),
        ('sever',.76,360,'血脉断裂','tethers snap'),
        ('blood_eruption',2.32,54,'血海沸爆','blood erupts'),
        ('bite',.92,101,'肋笼咬合','ribs snap shut'),
        ('stagger',1.86,124,'倒地痛嚎','howls in pain'),
        ('death',3.24,79,'血炉熄灭','furnace falls silent'))):
        t = timeline(span)
        grit = filtered_noise(t,180,2100,1110+i)
        crack = filtered_noise(t,1250,8300,1130+i)
        u = np.maximum(0,t-.11)
        pitch = tau*hz*(t-.33*t*t/span)+.55*np.sin(91*t)
        throat = np.tanh(2*np.sin(pitch)+np.sin(2.07*pitch)+grit)*(.6+grit)
        impact = sfx_themes.moloch_impact(t)
        metal = sfx_themes.moloch_metal(t, hz)
        if name in ('anvil_smash','bite','sever'):
            dry = metal+impact*(1.3 if i==2 else .48)+crack*(envelope(t,.001,.038)+envelope(u,.002,.058))
            if name=='bite': dry += throat*envelope(u,.009,.19)
        elif name=='self_flay':
            dry = (grit+.4*crack)*(.45+.4*np.sin(tau*(18*t+14*t*t)))*envelope(t,.05,.43)
            dry += .31*np.sin(pitch+4*np.sin(50*t))*envelope(u,.01,.32)
        elif name=='blood_eruption':
            dry = impact*1.35+(grit+.29*crack)*envelope(t,.025,.69)+filtered_noise(t,30,220,1164)*3
            dry *= np.exp(-.9*t)
        else:
            dry = (throat+.17*crack)*envelope(t,.08,span*.39)+.25*metal+.31*impact
            if name=='death': dry += .33*additive(u,84, sfx_themes.MOLOCH["death_partials"])
        yield name,reverb(dry,1190+i,.52),'摩洛克：'+zh,'Moloch: '+en


def guidance_cues():
    for seed, (name, zh, en, notes, delay, decay) in enumerate((
        ("wayfinding_echo", "罪域寻路脉冲回响", "Wayfinding pulse echoes", (659, 988, 1318, 988), .138, .31),
        ("stat_rise", "战斗增益提升", "Combat power rises", (740, 1109), .055, .09),
        ("guide_milestone", "启示录：里程碑达成", "Apocalypse: milestone reached", (392, 494, 587, 784), .104, .23),
    ), 1341):
        if name == "stat_rise":
            # F#5/C#6 metal strikes over an F#3 single-string bed; guide_milestone stays untouched.
            yield name, stat_rise(), zh, en
            continue
        t = timeline(delay * len(notes) + 3 * decay)
        wave = sum(sfx_themes.guidance_chime(np.maximum(t - i * delay, 0), hz, decay)
                   for i, hz in enumerate(notes))
        wave += filtered_noise(t, 680, 4100, seed) * envelope(t, .012, decay) * .19
        yield name, reverb(wave, seed, decay * 2), zh, en


def cross_cues():
    """A shared falling impact under four distinct spatial gestures."""
    impact = sfx_themes.cross_impact
    glint = sfx_themes.cross_glint

    t = timeline(1.05)
    shards = sum(glint(np.maximum(0, t-delay), hz) for delay, hz in
                 [(0, 932), (.023, 1397), (.072, 1864), (.14, 1244), (.22, 2349)])
    crack = filtered_noise(t, 2300, 14500, 1201) * envelope(t, .001, .052)
    yield 'gold_shatter', reverb(.8*impact(t, 86)+.77*crack+shards, 1202), '碎金爆裂：金壳迸碎', 'Gilded shell shatters'

    t = timeline(1.72)
    swirl = (.64+.36*np.cos(tau*(3*t+1.6*t*t))) * filtered_noise(t, 140, 3200, 1203)
    heat = np.sin(tau*(97*t+52*t*t)) * envelope(t, .13, .39)
    vortex = 1.65*swirl*envelope(t, .044, .48)+.45*heat+.65*impact(t, 62)+.48*glint(t, 698)
    yield 'gold_vortex', reverb(vortex, 1204), '烈金炎涡：熔火回旋', 'Molten vortex roars'

    t = timeline(.96)
    back = np.maximum(0, t-.112)
    sweep = filtered_noise(t, 550, 9400, 1205) * (envelope(t, .04, .07)+envelope(back, .016, .065))
    arc = np.sin(tau*(168*t+840*t*t))*envelope(t, .02, .071)
    yield 'blood_shadow', reverb(sweep+.57*arc+.71*impact(back, 92)+glint(back, 1046), 1206), \
        '血影共斩：双刃交鸣', 'Blood and shadow blades cross'

    t = timeline(2.85)
    boom = np.maximum(0, t-.28)
    chord = sum(glint(np.maximum(0, t-i*.09), hz) for i, hz in enumerate((523, 659, 784)))
    toll = additive(boom, 130.81, sfx_themes.CROSS["toll_partials"])
    blast = filtered_noise(t, 60, 1700, 1207)*envelope(boom, .004, .36)
    yield 'eclipse_trinity', reverb(chord+toll+1.4*impact(boom, 49)+1.55*blast, 1208, 1.16), \
        '三罪蚀天：蚀天裂爆', 'Eclipse Trinity erupts'


def ambient_cues():
    yield "mirror_ambient", sfx_themes.ambient_bed(
        32, 1600, (68, 265), (185, 750), (580, 2400, .30),
        [(82.41, .38), (164.82, .22), (247.23, .19), (493.9, .115), (741.1, .055)], 3.8
    ), "倒影裂隙：晶谷风鸣", "Wind hums through the crystal valley", .55, .078
    yield "treasury_ambient", sfx_themes.ambient_bed(
        34, 1700, (40, 126), (74, 272), (280, 880, .18),
        [(54.99, .53), (73.42, .34), (110.05, .17), (223.6, .085), (397.3, .042)], 4.6
    ), "沉没黄金圣库：穹顶下暗流回荡", "Currents echo beneath the vault", .54, .080
    yield "fissure_ambient", sfx_themes.ambient_bed(
        32, 1800, (31, 107), (82, 345), (320, 1960, .43),
        [(43.65, .53), (65.41, .28), (87.31, .23), (131.6, .13)], 2.7
    ), "烬裂熔渊：地脉低鸣", "Deep magma rumbles", .56, .082


def ambient_additions():
    yield from sfx_themes.ambient_additions()

def check_loop(frames):
    """Measure decoded PCM, using equal half-second windows at both ends and center."""
    if len(frames) < 24 * RATE:
        raise ValueError("ambient loop shorter than 24 seconds")
    window = RATE // 2
    start = (len(frames) - window) // 2
    middle = rms(frames[start:start + window])
    level = rms(frames)
    if min(middle, level) < 1e-8:
        raise ValueError("silent ambient loop or center")
    head = rms(frames[:window]) / middle
    tail = rms(frames[-window:]) / middle
    jump = float(np.max(np.abs(frames[-1] - frames[0])))
    end = rms(frames[-RATE // 50:]) / level
    if not (.55 <= head <= 1.50 and .55 <= tail <= 1.50 and jump <= .03 and end >= .35):
        raise ValueError(f"ambient seam: head/mid={head:.4f}, tail/mid={tail:.4f}, "
                         f"jump={jump:.6f}, last20ms/full={end:.4f}")
    return dict(rms=level, head_ratio=head, tail_ratio=tail, jump=jump, last20_ratio=end)


def check_ogg(source, ambient=False):
    raw = source if isinstance(source, bytes) else Path(source).read_bytes()
    if not raw.startswith(b"OggS"):
        raise ValueError("missing OggS header")
    with sf.SoundFile(io.BytesIO(raw)) as stream:
        if (stream.format, stream.subtype, stream.samplerate) != ("OGG", "VORBIS", RATE):
            raise ValueError("expected 44.1 kHz Ogg Vorbis")
        if stream.channels not in (1, 2) or not 0 < stream.frames <= RATE * 600:
            raise ValueError("invalid channel count or duration")
        frames = stream.read(dtype="float32", always_2d=True)
        if len(frames) != stream.frames or not np.isfinite(frames).all() or np.abs(frames).max() < .0001:
            raise ValueError("truncated, invalid or silent sound")
        if ambient or (not isinstance(source, bytes) and Path(source).stem.endswith("_ambient")):
            check_loop(frames)
        return frames


def encode(samples, path, loop=False, peak=.8, target_rms=None):
    """Accept [frames] for positional audio or [frames,2] for non-positional stereo."""
    data = np.array(samples, dtype=float, copy=True)
    if data.ndim not in (1, 2) or (data.ndim == 2 and data.shape[1] not in (1, 2)):
        raise ValueError("expected mono or stereo frames")
    if not data.size or not np.isfinite(data).all() or np.abs(data).max() < 1e-8:
        raise ValueError("empty or silent sound")
    if not 0 < peak <= 1 or target_rms is not None and not 0 < target_rms <= peak:
        raise ValueError("invalid peak or target RMS")
    if not loop:
        fade = min(len(data), RATE // 50)
        data[-fade:] *= np.linspace(1, 0, fade).reshape((-1,) + (1,) * (data.ndim - 1))
    if target_rms is None:
        data *= peak / np.abs(data).max()
    else:
        data *= target_rms / rms(data)
        # Unity gain below the knee. Reserve headroom for lossy reconstruction.
        knee = .72 * peak
        hot = np.abs(data) > knee
        excess = (np.abs(data[hot]) - knee) / (peak - knee)
        data[hot] = np.sign(data[hot]) * (knee + (peak - knee) * np.tanh(excess))
    buffer = io.BytesIO()
    # Keep the Vorbis encoder's native stack bounded on Windows for long ambience.
    with sf.SoundFile(buffer, "w", RATE, 1 if data.ndim==1 else data.shape[1],
                      format="OGG", subtype="VORBIS") as stream:
        for off in range(0,len(data),16384):
            stream.write(data[off:off+16384])
    raw = buffer.getvalue()
    decoded = check_ogg(raw, ambient=path.stem.endswith("_ambient"))
    if path.exists():
        try:
            if np.array_equal(check_ogg(path), decoded):
                return  # Vorbis generates a random stream serial; avoid binary-only churn.
        except (ValueError, RuntimeError):
            pass
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(raw)


def publish(assets, name, samples, zh, en, stream=False, volume=None, loop=False, peak=.8, target_rms=None):
    if not re.fullmatch(r"[a-z0-9_]+", name):
        raise ValueError(f"invalid event name: {name}")
    if name.endswith("_ambient") and not (loop and stream is True):
        raise ValueError(f"{name} must be a streaming loop")
    if volume is not None and not 0 < volume <= 1:
        raise ValueError(f"invalid volume for {name}")
    variants = samples if isinstance(samples, (list, tuple)) and all(isinstance(x, np.ndarray) for x in samples) else [samples]
    if not variants:
        raise ValueError(f"empty sound set for {name}")
    sounds = []
    for index, wave in enumerate(variants, 1):
        key = name if len(variants) == 1 else f"{name}_{index}"
        if sfx_rework.applies(name):
            wave = sfx_rework.revoice(name, wave)
        encode(wave, assets / "sounds" / f"{key}.ogg", loop=loop, peak=peak, target_rms=target_rms)
        item = {"name": f"sincrown:{key}"}
        if stream:
            item["stream"] = True
        if volume is not None:
            item["volume"] = volume
        sounds.append(item if len(item) > 1 else item["name"])
    registry = assets / "sounds.json"
    events = read_json(registry) if registry.exists() else {}
    subtitle = "subtitles.sincrown." + name
    # Avoid reopening shared registry/locale files for writing on every unchanged cue.
    record = {"subtitle": subtitle, "sounds": sounds}
    if events.get(name) != record:
        events[name] = record
        write_json(registry, events)
    for locale, text in (("zh_cn", zh), ("en_us", en)):
        lang = assets / "lang" / f"{locale}.json"
        table = read_json(lang) if lang.exists() else {}
        if table.get(subtitle) != text:
            table[subtitle] = text
            write_json(lang, table)


def seed_cues():
    # Tightening membrane, accelerating dry snaps and short, low cartilage creaks.
    t = timeline(1.4)
    crack = .32 * filtered_noise(t, 130, 720, 721) * np.sin(np.pi*t/1.4)**2
    for i, onset in enumerate((.01, .17, .46, .58, .79, .88, .96, 1.015, 1.05)):
        u = np.maximum(t-onset, 0)
        snap = filtered_noise(t, 1200, 8200, 722+i) * envelope(u, .0006, .016)
        pull = np.sin(tau*(118*u - 1.4*np.exp(-80*u))) * envelope(u, .002, .048)
        crack += (.48+.06*i) * (snap + .73*pull)
    yield 'sin_seed_crack', reverb(crack, 732, .28), '罪种撕裂骨肉', 'A Sin Seed splits bone and flesh'

    t = timeline(1.15)
    thud = np.sin(tau*(48*t-3*np.exp(-38*t))) * envelope(t, .002, .14)
    splinters = additive(t, 995, sfx_themes.ENVY['cast_glass_partials'])
    tear = filtered_noise(t, 320, 4100, 733) * envelope(t, .003, .095)
    yield 'sin_seed_birth', reverb(thud + .75*tear + .35*splinters, 734, .51), '罪裔破壳而出', 'A sinborn breaks free'

    t = timeline(3.8)
    bell = additive(t, 76, sfx_themes.ALTAR['awaken_bronze_partials'])
    wave = np.sin(tau*(42*t-5*np.exp(-13*t))) * envelope(t, .007, .48)
    wind = filtered_noise(t, 85, 1600, 735) * envelope(t, .14, .43)
    yield 'sin_seed_prime', reverb(bell + .88*wave + .52*wind, 736, 1.4), '原罪钟鸣，冲击波扩散', 'Prime Sin tolls, sending out a shockwave'


def publish_seeds(assets):
    fields = []
    for cue in seed_cues():
        publish(assets, *cue)
        field = cue[0].removeprefix('sin_').upper()
        fields.append(f'    public static final Supplier<SoundEvent> {field} = register("{cue[0]}");')
    if assets == ASSETS:
        path = ROOT/'src/main/java/com/sincrown/registry/ModSounds.java'
        original = path.read_text(encoding='utf-8')
        start = original.index('\n', original.index('// BEGIN generated sin seed sounds'))
        end = original.index('    // END generated sin seed sounds', start)
        updated = original[:start] + '\n' + '\n'.join(fields) + '\n' + original[end:]
        if updated != original:
            path.write_text(updated, encoding='utf-8')


def publish_realm(assets, cues):
    for cue in cues:
        if cue[0].endswith("_ambient"):
            publish(assets, *cue[:4], stream=True, loop=True, volume=cue[4], peak=.36, target_rms=cue[5])
        elif cue[0].endswith("_addition"):
            publish(assets, *cue, volume=.40, peak=.32, target_rms=.044)
        elif cue[0].startswith(("asmodeus_", "lucifer_")):
            # Match the soft, sustained bow to the high-crest-factor lash cues.
            publish(assets, *cue, target_rms=.108)
        else:
            publish(assets, *cue)


def build(assets=ASSETS):
    publish_seeds(assets)
    for name, wave, zh, en in beelzebub_cues():
        publish(assets, 'beelzebub_'+name, wave, '别西卜：'+zh, 'Beelzebub: '+en)
    publish_realm(assets, banquet_cues())
    publish_realm(assets, slumber_cues())
    publish_realm(assets, garden_cues())
    publish_realm(assets, firmament_cues())
    publish_realm(assets, asmodeus_cues())
    publish_realm(assets, lucifer_cues())
    publish_realm(assets, belphegor_cues())
    for name, samples, zh, en, volume, level in ambient_cues():
        publish(assets, name, samples, zh, en, stream=True, volume=volume, loop=True, peak=.36, target_rms=level)
    for cue in ambient_additions():
        publish(assets, *cue, volume=.40, peak=.32, target_rms=.044)
    publish(assets, "mirror_cast", mirror_cast(), "倒影裂开", "Reflection fractures")
    publish(assets, "resonance", resonance(), "原罪共鸣", "Sins resonate")
    publish(assets, "altar_awaken", altar_awaken(), "罪环鸣响，倒影苏醒", "Sin ring tolls and awakens")
    publish(assets, "altar_pedestal_place", altar_pedestal_place(), "基座：晶石轻碰", "Pedestal clinks")
    publish(assets, "ui_skill_unlock", ui_skill_unlock(), "技能解锁：琴鸣碎镜", "Skill unlocked: piano and shattering mirror")
    publish(assets, "ui_click", ui_click(), "石键沉响", "Stone key lands heavily")
    for name, samples, zh, en in envy_cues():
        publish(assets, "envy_"+name, samples, zh, en)
    for name, samples, zh, en in greed_cues():
        publish(assets, "greed_"+name, samples, zh, en)
    for name, samples, zh, en in gluttony_cues():
        publish(assets, "gluttony_"+name, samples, zh, en)
    for name, variants, zh, en, peak, target_rms in gluttony_mass_cues():
        publish(assets, "gluttony_"+name, variants, zh, en, peak=peak, target_rms=target_rms)
    for name, samples, zh, en in sloth_cues():
        publish(assets, "sloth_"+name, samples, zh, en)
    for name, samples, zh, en in pride_cues():
        publish(assets, "pride_"+name, samples, zh, en)
    for name, samples, zh, en in lust_cues():
        publish(assets, "lust_"+name, samples, zh, en)
    for name, samples, zh, en in wrath_cues():
        publish(assets, "wrath_"+name, samples, zh, en)
    for name, samples, zh, en in rift_cues():
        publish(assets,name,samples,zh,en)
    for name, samples, zh, en in treasury_cues():
        publish(assets,name,samples,zh,en)
    for cue in fissure_cues():
        publish(assets,*cue)
    for cue in guidance_cues():
        publish(assets, *cue)
    for cue in cross_cues():
        publish(assets, *cue)
    for name, samples, zh, en in moloch_cues():
        publish(assets, "wrath_boss_"+name, samples, zh, en)
    for name, samples, zh, en in boss_cues():
        publish(assets, "boss_"+name, samples, zh, en)
    for name, samples, zh, en in sovereign_cues():
        publish(assets, "greed_boss_"+name, samples, zh, en)


if __name__ == "__main__":
    build()
