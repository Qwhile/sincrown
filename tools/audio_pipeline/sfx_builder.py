"""Render spatial Vorbis cues and merge their event/subtitle registrations."""
import io
from math import pi, tau
import re
import sys
from pathlib import Path

import numpy as np
import soundfile as sf

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from art_pipeline.common import ASSETS, read_json, write_json

RATE = 44_100


def timeline(seconds):
    return np.arange(round(seconds * RATE), dtype=float) / RATE


def envelope(t, attack, decay):
    return (1 - np.exp(-t / attack)) * np.exp(-t / decay)


def additive(t, fundamental, partials):
    """Inharmonic ratios and independent decay times give glass its ringing tail."""
    return sum(gain * np.sin(2 * np.pi * fundamental * ratio * t) * envelope(t, .003, decay)
               for ratio, gain, decay in partials)


def filtered_noise(t, low, high, seed):
    noise = np.random.default_rng(seed).standard_normal(len(t))
    f = np.fft.rfftfreq(len(t), 1 / RATE)
    band = (1 - np.exp(-(f / low) ** 4)) * np.exp(-(f / high) ** 4)
    return np.fft.irfft(np.fft.rfft(noise) * band, len(t))


def rms(signal):
    return float(np.sqrt(np.mean(np.square(signal, dtype=np.float64))))


def snap_freq(hz, seconds):
    return max(1, round(hz * seconds)) / seconds


def periodic_noise(seconds, low_hz, high_hz, seed):
    """Unit-RMS noise on the loop's own Fourier grid, with cosine shoulders."""
    n = int(seconds * RATE)
    if n < 2 or not 0 <= low_hz < high_hz <= RATE / 2:
        raise ValueError("invalid noise duration or frequency band")
    f = np.fft.rfftfreq(n, 1 / RATE)
    edge = np.minimum(f - low_hz, high_hz - f) / (.18 * (high_hz - low_hz))
    spectrum = np.fft.rfft(np.random.default_rng(seed).standard_normal(n))
    spectrum *= .5 - .5 * np.cos(pi * np.clip(edge, 0, 1))
    noise = np.fft.irfft(spectrum, n)
    level = rms(noise)
    if not level:
        raise ValueError("noise band contains no Fourier bins")
    return noise / level


def circular_reverb(dry, seed, decay_s=2.4, wet=.35):
    """N-point convolution wraps the decaying room response across the seam."""
    dry = np.asarray(dry, dtype=float)
    n = len(dry)
    if n < 2 or decay_s <= 0 or not 0 <= wet <= 1:
        raise ValueError("invalid circular reverb parameters")
    t = np.arange(min(n, max(2, round(decay_s * RATE)))) / RATE
    impulse = filtered_noise(t, 32, 3400, seed) * envelope(t, .032, decay_s / 6)
    response = np.fft.rfft(impulse, n)
    if dry.ndim == 2:
        response = response[:, None]
    room = np.fft.irfft(np.fft.rfft(dry, axis=0) * response, n, axis=0)
    room *= rms(dry) / max(rms(room), 1e-12)
    return (1 - wet) * dry + wet * room


def loop_crossfade(signal, fade_s=3.0):
    """Fold the extra tail over the head, leaving exactly N - fade frames."""
    signal = np.asarray(signal, dtype=float)
    fade = round(fade_s * RATE)
    if signal.ndim not in (1, 2) or fade < 2 or 2 * fade > len(signal):
        raise ValueError("invalid overlap for loop crossfade")
    phase = np.linspace(0, pi / 2, fade)
    if signal.ndim == 2:
        phase = phase[:, None]
    result = signal[:-fade].copy()
    result[:fade] = signal[:fade] * np.sin(phase) + signal[-fade:] * np.cos(phase)
    return result


def stereo_ambient(left, right, width=.65):
    """Narrow the side component while preserving the mono downmix."""
    mid = (left + right) * .5
    side = (left - right) * (.5 * width)
    return np.column_stack((mid + side, mid - side))


def reverb(dry, seed, tail=.64):
    t = timeline(tail)
    impulse = filtered_noise(t, 160, 6500, seed) * envelope(t, .022, tail / 5)
    impulse *= .32 / np.linalg.norm(impulse)
    impulse[0] = 1
    for delay, amount in [(.029, .16), (.071, -.10), (.117, .08)]:
        impulse[int(delay * RATE)] += amount
    n = len(dry) + len(impulse) - 1
    return np.fft.irfft(np.fft.rfft(dry, n) * np.fft.rfft(impulse, n), n)


def mirror_cast():
    t = timeline(.92)
    glass = additive(t, 740, [(1, .52, .22), (1.503, .37, .30), (2.71, .19, .13), (4.17, .11, .08)])
    flash = filtered_noise(t, 2000, 13000, 13) * envelope(t, .0008, .032)
    lift = np.sin(2 * np.pi * (180 * t + 490 * t**2)) * envelope(t, .038, .088)
    return reverb(glass + .5 * lift + .46 * flash, 19)


def resonance():
    t = timeline(1.48)
    ring = additive(t, 246.94, [(1, .44, .41), (2, .34, .49), (3.01, .29, .38), (4.5, .16, .24)])
    heart = np.sin(2 * np.pi * (56 * t + 3 * (1 - np.exp(-25 * t)))) * envelope(t, .009, .16)
    echo = np.pad(heart, (round(.213 * RATE), 0))[:len(t)]
    air = filtered_noise(t, 400, 2800, 37) * envelope(t, .07, .26)
    return reverb(.9 * heart + .56 * echo + ring + .54 * air, 22, .82)


def altar_awaken():
    t = timeline(4.1)
    bronze = additive(t, 110, [(1, .56, 1.16), (1.998, .42, 1.38), (2.401, .31, .89),
                                (3.011, .26, .74), (4.126, .16, .6), (5.44, .11, .25)])
    depths = np.sin(2*np.pi*(55*t + 2.5*(1 - np.exp(-14*t)))) * envelope(t, .025, .87)
    depths *= .7 + .3*np.cos(2*np.pi*3.4*t)
    strike = filtered_noise(t, 440, 4300, 90) * envelope(t, .001, .036)
    crystal = additive(np.maximum(t-.18, 0), 880, [(1, .18, .92), (1.503, .13, .87), (2.003, .09, .61)])
    return reverb(bronze + .87*depths + .74*strike + crystal, 51, 1.35)


def altar_pedestal_place():
    t = timeline(.47)
    chip = filtered_noise(t, 2700, 11900, 55)*envelope(t, .0005, .009)
    glass = additive(t, 1244.5, [(1, .52, .102), (1.514, .32, .072), (2.744, .2, .043)])
    knock = np.sin(2*np.pi*(180*t - 1.35*np.exp(-85*t)))*envelope(t, .001, .026)
    return reverb(.53*chip + glass + .8*knock, 57, .31)


def ui_skill_unlock():
    t = timeline(1.22)
    notes = sum(additive(np.maximum(t-delay, 0), hz, [(1, .4, .24), (2.01, .15, .11), (3.1, .08, .086)])
                for delay, hz in ((0, 659.25), (.072, 987.77), (.164, 1318.51), (.26, 1975.53)))
    shimmer = filtered_noise(t, 2100, 5900, 93) * envelope(t, .032, .084)
    return reverb(notes + .31*shimmer, 68, .64)


def ui_click():
    t = timeline(.13)
    stone = filtered_noise(t, 380, 2000, 21)*envelope(t, .0005, .014)
    catch = filtered_noise(t, 1400, 8200, 88)*envelope(np.maximum(t-.028, 0), .001, .008)
    body = additive(t, 158, [(1, .42, .019), (2.29, .27, .012), (5.61, .15, .01)])
    return reverb(body + .8*stone + .21*catch, 74, .15)


def envy_cues():
    def glass(t, hz):
        return additive(t, hz, [(1,.5,.23),(1.507,.26,.18),(2.67,.13,.092),(3.96,.075,.06)])

    def sweep(t, start, rate, attack, decay):
        return np.sin(2*np.pi*(start*t + rate*t*t/2))*envelope(t, attack, decay)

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
    wave = additive(t,61.735,[(1,.78,.72),(2.008,.42,.86),(3.001,.35,.63),(6,.16,.72),(9.1,.15,.58)])
    wave *= .75 + .25*np.sin(2*np.pi*(2*t+3*t*t))
    wave += filtered_noise(t,70,4200,203)*envelope(t,.012,.32)
    wave += sum(.35*glass(np.maximum(t-i*.057,0),hz) for i,hz in enumerate((493.88,740,987.77,1480)))
    yield "ultimate", reverb(wave,229,1.34), "万象窃影展开", "Omniscient Mimicry unfolds"

    t = timeline(1.56)
    chord = sum(additive(np.maximum(t-i*.105,0),hz,[(1,.58,.46),(2,.21,.31),(3.01,.13,.28)])
                for i,hz in enumerate((587.33,880)))
    yield "resonance", reverb(chord+.22*glass(np.maximum(t-.23,0),1760),214,.76), "竞逐共鸣和弦", "Rivals resonate"


def greed_cues():
    """A stamped coin and a low vault bell recur through all eight cues."""
    def strike(t, hz, start=0, decay=.18):
        x = np.maximum(0, t-start)
        return additive(x, hz, [(1, 1, decay), (2.43, .46, decay*.54), (3.9, .22, decay*.32),
                                (5.21, .12, decay*.25)])

    t = timeline(.54)
    coins = sum(g*strike(t,f,at,.1) for at,f,g in [(0,1470,1),(.048,1980,.75),(.133,1648,.54),(.19,2100,.32)])
    yield "coin", reverb(coins,401,.21), "罪金币叮当作响", "Sin coins clink"

    t = timeline(.9)
    paper = filtered_noise(t,1300,7900,402) * envelope(t,.027,.064) * (1+.55*np.sin(138*t))
    blow = np.maximum(t-.14,0)
    hammer = np.sin(tau*(68*blow-1.6*np.exp(-blow*90))) * envelope(blow,.002,.15)
    yield "ledger", reverb(.8*paper + hammer + .57*strike(t,253,.14,.27),403,.46), \
        "账簿翻动，金锤落下", "Ledger rustles, hammer falls"

    t = timeline(1.05)
    crack = filtered_noise(t,410,4600,404)*envelope(t,.002,.08)
    shimmer = sum(strike(t,hz,.045*i,.19) for i,hz in enumerate((370,554,740,1109,1480,2218)))
    yield "midas", reverb(crack+.42*shimmer,405), "点金震波穿过岩层", "Gilding ripples through stone"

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

    t = timeline(.48)
    yield "allocate", reverb(strike(t,987.77,0,.08)+strike(t,1479.98,.058,.094),412,.19), \
        "金秤落定，财力分配", "Scales settle, wealth assigned"


def wrath_cues():
    """The same iron shell resonates above a damped double pulse and hot slag."""
    def beat(t, hz, decay=.14):
        body = np.sin(tau*(hz*t - 1.6*np.exp(-t*48))) + .3*np.sin(tau*hz*1.98*t)
        return body * envelope(t, .008, decay)

    def iron(t, hz, decay):
        return additive(t, hz, [(1,.58,decay),(1.503,.38,decay*.73),
                                 (2.76,.21,decay*.5),(4.31,.13,decay*.28)])

    def slag(t, seed, span):
        rng = np.random.default_rng(seed)
        hiss = filtered_noise(t, 600, 9800, seed)
        cracks = sum(envelope(np.maximum(t-start,0), .0004, duration)
                     for start,duration in rng.uniform((0,.003),(span,.022),(16,2)))
        return hiss * (.52*envelope(t,.006,span*.52) + cracks*.66)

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
    def metal(t,hz):
        return additive(t,hz,[(1,.6,.32),(1.459,.34,.21),(2.712,.25,.16),(5.106,.12,.083)])

    def rush(t,delay,seed,low,high,attack,decay):
        return filtered_noise(t,low,high,seed)*envelope(np.maximum(t-delay,0),attack,decay)

    t=timeline(3.45)
    rise=np.sin(tau*(52*t+59*t*t))*envelope(t,.38,.54)
    tone=metal(t,164.81)+.67*metal(np.maximum(t-.24,0),261.63)
    bloom=additive(np.maximum(t-.46,0),82.41,[(1,.9,.7),(2.01,.59,.83),(6,.27,.78)])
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
    def glass(t, hz):
        return additive(t, hz, [(1,.52,.61),(1.012,.22,.39),(1.504,.31,.45),(2.73,.12,.19),(4.11,.07,.11)])

    def choir(t, hz, decay):
        return additive(t, hz, [(1,.94,decay),(1.995,.4,decay*.82),(3.013,.28,decay*.9),(5,.15,decay*.5)])

    def crack(t, seed, span):
        rng = np.random.default_rng(seed)
        out = filtered_noise(t, 940, 11500, seed)*envelope(t,.001,.071)
        for i in range(17):
            dt = np.maximum(t-span*(i/17)**2,0)
            out += glass(dt, rng.uniform(720, 2380))*np.exp(-dt/.15-i/9)*.64
        return out

    def depth(t, base, decay):
        return np.sin(tau*(base*t - 4.17*np.exp(-33*t))) * envelope(t,.002,decay)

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
    brass = [(1,.62,.32),(2.12,.32,.19),(3.61,.16,.12),(5.22,.07,.08)]
    iron = [(1,.73,.41),(1.48,.38,.29),(3.35,.26,.19),(7.13,.12,.12)]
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
    heart = (.64+u)*pulse+.35*gears+.14*choir*u**1.6+additive(t,369,[(1,.51,.7),(1.51,.23,.9)])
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
            signal += additive(x,hz,[(1,.74,.42),(1.49,.35,.28),(3.17,.16,.38),(5.43,.12,.12)])
            signal += weight*np.sin(tau*(51*x-2*np.exp(-x*31)))*envelope(x,.004,.19)
            signal += noise*envelope(x,.002,.061)*(.84 if i in (2,3) else .36)
        if key == 'counter':
            signal += filtered_noise(t,90,1650,759)*np.exp(-((t-.12)/.09)**2)*1.6
        if key in ('summon','death'):
            signal += .37*np.sin(tau*54*t+3*np.sin(14*t))*envelope(t,.18,1.1)
        yield key,reverb(signal,761+i,1.4 if key=='death' else .73),'玛门：'+zh,'Mammon '+en


def fissure_cues():
    def ring(t,hz):
        return additive(t,hz,[(1,.52,.25),(1.54,.21,.33),(2.65,.18,.16),(4.07,.15,.4)])

    def gurgle(t,seed,n):
        rng=np.random.default_rng(seed)
        out=filtered_noise(t,160,900,seed)*.42
        for delay,hz in zip(rng.uniform(0,t[-1]*.8,n),rng.uniform(135,780,n)):
            u=np.maximum(0,t-delay)
            out+=.34*np.sin(tau*hz*u*(1+7*u))*envelope(u,.003,.022)
        return out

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
        impact = np.sin(tau*(49*t+3.4*(1-np.exp(-19*t))))*envelope(t,.006,.29)
        metal = additive(t,hz,[(1,.43,.28),(1.72,.22,.46),(4.16,.19,.3),(6.33,.12,.19)])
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
            if name=='death': dry += .33*additive(u,84,[(1,1,1.3),(2.3,.5,.72)])
        yield name,reverb(dry,1190+i,.52),'摩洛克：'+zh,'Moloch: '+en


def guidance_cues():
    for seed, (name, zh, en, notes, delay, decay) in enumerate((
        ("wayfinding_echo", "罪域寻路脉冲回响", "Wayfinding pulse echoes", (659, 988, 1318, 988), .138, .31),
        ("stat_rise", "战斗增益提升", "Combat power rises", (740, 1109), .055, .09),
        ("guide_milestone", "启示录：里程碑达成", "Apocalypse: milestone reached", (392, 494, 587, 784), .104, .23),
    ), 1341):
        t = timeline(delay * len(notes) + 3 * decay)
        wave = sum(additive(np.maximum(t - i * delay, 0), hz,
                            [(1, .54, decay), (2.01, .18, decay*.59), (3.47, .08, .052)])
                   for i, hz in enumerate(notes))
        wave += filtered_noise(t, 680, 4100, seed) * envelope(t, .012, decay) * .19
        yield name, reverb(wave, seed, decay * 2), zh, en


def cross_cues():
    """A shared falling impact under four distinct spatial gestures."""
    def impact(t, hz):
        return np.sin(tau * (hz*t + 4*(1-np.exp(-34*t)))) * envelope(t, .003, .18)

    def glint(t, hz):
        return additive(t, hz, [(1, .52, .23), (1.51, .25, .16), (2.76, .15, .09)])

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
    toll = additive(boom, 130.81, [(1, .64, .75), (2.01, .37, .82), (3, .31, .68), (4.49, .15, .5)])
    blast = filtered_noise(t, 60, 1700, 1207)*envelope(boom, .004, .36)
    yield 'eclipse_trinity', reverb(chord+toll+1.4*impact(boom, 49)+1.55*blast, 1208, 1.16), \
        '三罪蚀天：蚀天裂爆', 'Eclipse Trinity erupts'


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


def ambient_cues():
    yield "mirror_ambient", ambient_bed(
        32, 1600, (68, 265), (185, 750), (580, 2400, .30),
        [(82.41, .38), (164.82, .22), (247.23, .19), (493.9, .115), (741.1, .055)], 3.8
    ), "倒影裂隙：晶谷风鸣", "Wind hums through the crystal valley", .55, .078
    yield "treasury_ambient", ambient_bed(
        34, 1700, (40, 126), (74, 272), (280, 880, .18),
        [(54.99, .53), (73.42, .34), (110.05, .17), (223.6, .085), (397.3, .042)], 4.6
    ), "沉没黄金圣库：穹顶下暗流回荡", "Currents echo beneath the vault", .54, .080
    yield "fissure_ambient", ambient_bed(
        32, 1800, (31, 107), (82, 345), (320, 1960, .43),
        [(43.65, .53), (65.41, .28), (87.31, .23), (131.6, .13)], 2.7
    ), "烬裂熔渊：地脉低鸣", "Deep magma rumbles", .56, .082


def ambient_additions():
    """One-shots have their own reverb tails; biome RNG determines the spacing."""
    t = timeline(3.6)
    glass = sum(additive(np.maximum(t - at, 0), hz, [(1, .56, .65), (1.507, .19, .39), (2.71, .09, .23)])
                for at, hz in ((0, 988), (.173, 1480)))
    crystal = np.sin(tau * 659.25 * t + .17 * np.sin(29 * t)) * envelope(t, .14, .71)
    crystal += .4 * np.sin(tau * 1320.7 * t) * envelope(t, .26, .52)
    yield "mirror_ambient_addition", [reverb(glass, 1611, 1.6), reverb(crystal, 1612, 1.8)], \
        "远处碎镜与冷晶轻鸣", "Distant mirror shards and crystals chime"

    t = timeline(4.8)
    bell = additive(t, 146.83, [(1, .72, 1.08), (2.013, .32, .89), (2.41, .19, .65), (4.13, .08, .49)])
    slide = filtered_noise(t, 430, 3100, 1710) * envelope(t, .074, .18)
    for at, hz, gain in ((.12, 1175, .33), (.31, 880, .21), (.365, 1319, .14)):
        slide += gain * additive(np.maximum(t - at, 0), hz, [(1, 1, .16), (2.43, .31, .08)])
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
    events[name] = {"subtitle": subtitle, "sounds": sounds}
    write_json(registry, events)
    for locale, text in (("zh_cn", zh), ("en_us", en)):
        lang = assets / "lang" / f"{locale}.json"
        table = read_json(lang) if lang.exists() else {}
        table[subtitle] = text
        write_json(lang, table)


def build(assets=ASSETS):
    for name, samples, zh, en, volume, level in ambient_cues():
        publish(assets, name, samples, zh, en, stream=True, volume=volume, loop=True, peak=.36, target_rms=level)
    for cue in ambient_additions():
        publish(assets, *cue, volume=.40, peak=.32, target_rms=.044)
    publish(assets, "mirror_cast", mirror_cast(), "倒影裂开", "Reflection fractures")
    publish(assets, "resonance", resonance(), "原罪共鸣", "Sins resonate")
    publish(assets, "altar_awaken", altar_awaken(), "罪环鸣响，倒影苏醒", "Sin ring tolls and awakens")
    publish(assets, "altar_pedestal_place", altar_pedestal_place(), "基座：晶石轻碰", "Pedestal clinks")
    publish(assets, "ui_skill_unlock", ui_skill_unlock(), "技能解锁：镜晶和鸣", "Skill unlocked: crystals sing")
    publish(assets, "ui_click", ui_click(), "石键轻响", "Stone key clicks")
    for name, samples, zh, en in envy_cues():
        publish(assets, "envy_"+name, samples, zh, en)
    for name, samples, zh, en in greed_cues():
        publish(assets, "greed_"+name, samples, zh, en)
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
