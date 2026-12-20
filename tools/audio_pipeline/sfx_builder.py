"""Render spatial Vorbis cues and merge their event/subtitle registrations."""
import io
from math import tau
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
    t=timeline(14)
    wind=sum(filtered_noise(t,lo,hi,302+i)*(.52+.35*np.cos(tau*(i+2)*t/14+i))
             for i,(lo,hi) in enumerate(((50,210),(150,580),(500,1250))))
    choir=sum(.025*np.sin(tau*(f*t+.12*np.cos(tau*t/7)))*(.54+.42*np.sin(tau*(i+1)*t/14))
              for i,f in enumerate((55,82.5,110,165,247.5)))
    for offset,hz in ((1.8,988),(4.3,739.99),(4.56,1480),(9.81,554),(11,880)):
        choir+=.019*metal(np.maximum(t-offset,0),hz)
    yield "mirror_ambient",(wind+choir)*np.minimum(1,3*np.minimum(t,14-t)),"裂隙：碎镜风鸣","Wind across broken mirrors"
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


def check_ogg(source):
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
        return frames


def encode(samples, path):
    """Accept [frames] for positional audio or [frames,2] for non-positional stereo."""
    data = np.array(samples, dtype=float, copy=True)
    if data.ndim not in (1, 2) or (data.ndim == 2 and data.shape[1] not in (1, 2)):
        raise ValueError("expected mono or stereo frames")
    if not data.size or not np.isfinite(data).all() or np.abs(data).max() < 1e-8:
        raise ValueError("empty or silent sound")
    fade = min(len(data), RATE // 50)
    data[-fade:] *= np.linspace(1, 0, fade).reshape((-1,) + (1,) * (data.ndim - 1))
    data *= .8 / np.abs(data).max()
    buffer = io.BytesIO()
    # Keep the Vorbis encoder's native stack bounded on Windows for long ambience.
    with sf.SoundFile(buffer, "w", RATE, 1 if data.ndim==1 else data.shape[1],
                      format="OGG", subtype="VORBIS") as stream:
        for off in range(0,len(data),16384):
            stream.write(data[off:off+16384])
    raw = buffer.getvalue()
    decoded = check_ogg(raw)
    if path.exists():
        try:
            if np.array_equal(check_ogg(path), decoded):
                return  # Vorbis generates a random stream serial; avoid binary-only churn.
        except (ValueError, RuntimeError):
            pass
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(raw)


def publish(assets, name, samples, zh, en):
    if not re.fullmatch(r"[a-z0-9_]+", name):
        raise ValueError(f"invalid event name: {name}")
    encode(samples, assets / "sounds" / f"{name}.ogg")
    registry = assets / "sounds.json"
    events = read_json(registry) if registry.exists() else {}
    subtitle = "subtitles.sincrown." + name
    events[name] = {"subtitle": subtitle, "sounds": [f"sincrown:{name}"]}
    write_json(registry, events)
    for locale, text in (("zh_cn", zh), ("en_us", en)):
        lang = assets / "lang" / f"{locale}.json"
        table = read_json(lang) if lang.exists() else {}
        table[subtitle] = text
        write_json(lang, table)


def build(assets=ASSETS):
    publish(assets, "mirror_cast", mirror_cast(), "倒影裂开", "Reflection fractures")
    publish(assets, "resonance", resonance(), "原罪共鸣", "Sins resonate")
    publish(assets, "altar_awaken", altar_awaken(), "罪环鸣响，倒影苏醒", "Sin ring tolls and awakens")
    publish(assets, "altar_pedestal_place", altar_pedestal_place(), "基座：晶石轻碰", "Pedestal clinks")
    publish(assets, "ui_skill_unlock", ui_skill_unlock(), "技能解锁：镜晶和鸣", "Skill unlocked: crystals sing")
    publish(assets, "ui_click", ui_click(), "石键轻响", "Stone key clicks")
    for name, samples, zh, en in envy_cues():
        publish(assets, "envy_"+name, samples, zh, en)
    for name, samples, zh, en in rift_cues():
        publish(assets,name,samples,zh,en)
    for name, samples, zh, en in boss_cues():
        publish(assets, "boss_"+name, samples, zh, en)


if __name__ == "__main__":
    build()
