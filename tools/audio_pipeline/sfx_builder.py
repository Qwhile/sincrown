"""Build the entire SinCrown sound pack from licensed, local sound effects."""
import io
import re
import sys
from pathlib import Path

import numpy as np
import soundfile as sf

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from art_pipeline.common import ASSETS, read_json, write_json
from audio_pipeline.foley_mix import RATE, cues, render, rms, is_loop, verify_bank
from audio_pipeline.foley_details import SCORES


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
        if ambient or (not isinstance(source, bytes) and is_loop(Path(source).stem)):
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
        # Preserve animation lengths, but don't boost a short hit because its
        # animation has a long silent recovery. Limit the loudest 100 ms.
        block = RATE // 10
        windows = np.add.reduceat(data ** 2, np.arange(0, len(data), block), axis=0)
        loudest = np.sqrt(windows.max() / block)
        level = max(rms(data), loudest / 2.1)
        if re.sub(r'_\d+$', '', path.stem) in SCORES:
            # Match the attack, independent of trailing animation silence.
            # Slide a 50 ms window in 10 ms steps to catch off-beat impacts.
            energy = np.r_[0., np.cumsum(data ** 2)]
            width, step = RATE // 20, RATE // 100
            attack = np.sqrt((energy[width::step] - energy[:-width:step]).max() / width)
            level = max(level, attack / 1.85)
            peak = min(peak, .63)
        data *= target_rms / level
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
    decoded = check_ogg(raw, ambient=is_loop(path.stem))
    if path.exists():
        try:
            if np.array_equal(check_ogg(path), decoded):
                return  # Vorbis generates a random stream serial; avoid binary-only churn.
        except (ValueError, RuntimeError):
            pass
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(raw)


def publish(assets, name, samples, zh, en, stream=False, volume=None, loop=False, peak=.8, target_rms=None, first=None):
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
        key = (first or name) if index == 1 else f"{name}_{index}"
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


def build(assets=ASSETS):
    verify_bank()
    for name, frames, first, layers, zh, en in cues():
        loop = is_loop(name)
        distant = name.endswith('_ambient_addition')
        variants = [render(name, frames, layers, i) for i in range(3)]
        publish(assets, name, variants, zh, en, first=first, stream=loop, loop=loop,
                volume=.55 if loop else .4 if distant else None,
                peak=.35 if loop or distant else .74,
                target_rms=.05 if loop else .04 if distant or name.endswith(('_idle', '_click')) else .073)


if __name__ == '__main__':
    build()
