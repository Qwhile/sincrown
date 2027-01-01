"""Offline sample editing. No oscillators, generated noise or MIDI layers."""
from functools import lru_cache
from hashlib import sha256
import json
from pathlib import Path
import re

import numpy as np
import soundfile as sf
from audio_pipeline.foley_details import SCORES, render_detail

RATE = 44100
HERE = Path(__file__).parent
BANK = HERE / 'foley'
SOURCES = json.loads((BANK / 'sources.json').read_text('utf8'))
TAKES = {
    'toll': 'toll',
    'air': 'whoosh1 whoosh2 whoosh3 whoosh4', 'rise': 'fire1 whoosh1 whoosh4',
    'glass': 'glass0 glass1 glass3 glass4', 'chime': 'wind0 wind2 wind3',
    'coin': 'coin0 coin1 coin2 coin3 coin4', 'chain': 'metal0 metal2 metal4',
    'click': 'button1 button2 rock2', 'page': 'book0 book4', 'bow': 'bow0',
    'blade': 'swing2 swing3 swing4', 'steel': 'sword0 sword1 sword4',
    'lash': 'whip0 whip1 whip3', 'arrow': 'arrow0 arrow3',
    'stone': 'rock0 rock1 rock2', 'hit': 'heavy1 heavy2 heavy4',
    'thunder': 'thunder0 thunder1 thunder2', 'fire': 'fire0 fire1 fire4',
    'growl': 'dragon3 dragon4 dragon1', 'roar': 'dragon1 dragon3 dragon4',
    'death': 'monster0 monster1 monster3', 'hurt': 'hurt0 hurt1 hurt3',
    'pulse': 'heartbeat1 heartbeat2 heartbeat4', 'wet': 'water0 water1 water2',
    'slime': 'slime0 slime1 slime2 slime3 slime4', 'bubble': 'bubble2 bubble3 bubble4',
    'gulp': 'gulp0 gulp1 gulp2', 'crunch': 'crunch0 crunch3 crunch4',
}


def cues():
    for line in (HERE / 'cues.tsv').read_text('utf8').splitlines():
        name, frames, first, layers, zh, en = line.split('\t')
        yield name, int(frames), first, layers.split(), zh, en


def is_loop(name):
    return bool(re.search(r'_ambient(?:_\d+)?$', name))


def verify_bank():
    for key, source in SOURCES.items():
        raw = (BANK / source['file']).read_bytes()
        if sha256(raw).hexdigest() != source['sha256'] or source['license'] != 'CC0-1.0':
            raise ValueError(f'Unverified audio source: {key}')


def rms(x):
    return float(np.sqrt(np.mean(np.square(x, dtype=np.float64))))


@lru_cache(None)
def sample(key):
    x, rate = sf.read(BANK / SOURCES[key]['file'], always_2d=True, dtype='float32')
    x = x.mean(axis=1)
    x -= x.mean()
    # Remove recording pre-roll, leaving a short lead-in for the transient.
    active = np.flatnonzero(abs(x) > abs(x).max() * .045)
    return x[max(0, active[0]-rate//100):active[-1]+rate//10], rate


def take(key, speed, length):
    x, rate = sample(key)
    step = speed * rate / RATE
    idx = np.arange(min(length, int((len(x)-1)/step))) * step
    i = idx.astype(np.int32)
    return x[i] + (x[i+1]-x[i]) * (idx-i)


def bed(key, frames, speed, offset):
    # Overlap successive takes, including the wrap back to frame zero.
    x = take(key, speed, frames + RATE)
    fade = min(RATE, len(x)//4)
    count = int(np.ceil(frames/(len(x)-fade)))
    y = np.zeros(frames)
    for start, end in zip(range(count), range(1, count+1)):
        a, b = start*frames//count, end*frames//count
        part = x[:b-a+fade].copy()
        part[:fade] *= np.linspace(0, 1, fade)
        part[-fade:] *= np.linspace(1, 0, fade)
        y[a:b] += part[:-fade]
        y[b % frames:b % frames + fade] += part[-fade:]
    return np.roll(y, offset) / rms(y)


def ambience(frames, layers, variant):
    speed = (.81, .9, .74)[variant]
    a, b = [bed(key, frames, speed + .06*i, (variant*7+i*3)*RATE) for i,key in enumerate(layers)]
    y = np.column_stack((a+.55*b, a+.55*np.roll(b, 118)))
    # Smooth the level across edits, including the circular join.
    block = RATE//2
    levels = np.sqrt(np.mean(y.reshape(-1,block,2)**2, axis=(1,2)))
    gain = np.interp(np.arange(frames), np.arange(len(levels))*block+block//2,
                     1/np.maximum(levels, .12), period=frames)
    y *= gain[:,None]
    for i in range(64):
        z = np.roll(y, i*RATE//4, axis=0)
        mid = rms(z[frames//2-block//2:frames//2+block//2])
        if (max(abs(z[0]-z[-1])) < .24 and rms(z[-882:]) > .58
                and all(.68 < rms(side)/mid < 1.35 for side in (z[:block],z[-block:]))):
            return z
    raise ValueError(f'No clean loop point for {layers}')


def render(name, frames, layers, variant):
    if is_loop(name):
        return ambience(frames, layers, variant)
    seed = int.from_bytes(sha256(name.encode()).digest()[:4], 'little')
    if name in SCORES:
        return render_detail(SCORES[name], frames, variant, seed, TAKES, take, RATE)
    mix = np.zeros(frames)
    base = .7 + .19 * (seed % 101)/100
    if name.startswith(('grub_', 'blister_', 'ui_', 'garden_', 'sloth_bow')):
        base += .18
    if name.endswith(('_idle','_death','_summon')):
        base -= .12

    def place(kind, at, level, index=0, limit=frames):
        pool = TAKES[kind].split()
        key = pool[(seed + variant + index) % len(pool)]
        speed = base * (1, .94, 1.04)[variant]
        start = round(at*RATE)
        if start >= frames:
            return
        x = take(key, speed, min(limit, frames-start))
        if kind == 'rise':
            x = x[::-1]
        # For long recordings of repeated actions, isolate the first strong attack.
        if kind not in ('rise','thunder','pulse'):
            onset = np.argmax(abs(x) > .24*max(abs(x).max(), 1e-9))
            x = x[max(0, onset-450):]
        fade = min(len(x)//4, 90)
        x[:fade] *= np.linspace(0,1,fade)
        tail = min(len(x)//3, 4400)
        x[-tail:] *= np.linspace(1,0,tail)
        mix[start:start+len(x)] += x * level / max(abs(x).max(), 1e-8)

    lead, accent = layers
    if name == 'asmodeus_waltz':
        for beat in range(3):
            place('blade', beat+.51, .32, beat, 10400)
            place('lash', beat+.755, 1, beat, 1800)
    else:
        place(lead, 0, 1)
        delay = min(frames/RATE*.18, (.055,.087,.025)[variant])
        place(accent, delay, (.55,.64,.48)[variant], 1)
        if name == 'belphegor_summon':
            place('toll', 1.35, .92)
            place('toll', 2.7, .85)
        elif name in ('greed_boss_heart_open','wrath_boss_umbilical_drain','beelzebub_gastric_boil'):
            for i, at in enumerate(np.cumsum(np.linspace(.75,.28,11))):
                place('pulse', at, .83, i, 12000)
        elif name in ('lucifer_sweep','greed_vortex'):
            for i in range(1,4):
                place(lead if name != 'greed_vortex' else 'coin', i*frames/RATE*.21, .75, i)
        if frames > 2.5*RATE:
            under = 'loop3' if name.startswith('wrath') else 'wind' if lead == 'rise' else 'cave1'
            floor = bed(under, frames, base, variant*RATE)
            floor[:4410] *= np.linspace(0,1,4410)
            floor[-22050:] *= np.linspace(1,0,22050)
            mix += floor * .042
            if frames >= 4*RATE and name != 'belphegor_summon':
                place(accent, frames/RATE*.62, .46, 2)
        # Keep short impacts from leaving a completely dead tail. These are
        # quiet reflections of the actual take, never generated tones.
        if frames > RATE and rms(mix[-RATE//4:]) < .001:
            dry = mix.copy()
            for delay, gain in ((.067, .15), (.117, .09), (.193, .055)):
                offset = round(delay * RATE)
                mix[offset:] += gain * dry[:-offset]
    return mix
