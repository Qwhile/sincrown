"""Bank layer loading and small reshaping helpers for SinCrown cue builders."""
import numpy as np
import soundfile as sf
from pathlib import Path
from audio_pipeline.sfx_dsp import RATE

BANK = Path(__file__).with_name("anyaudio_bank")
_CACHE = {}


def layer(name):
    if name not in _CACHE:
        path = BANK / f"{name}.wav"
        if not path.exists():
            raise FileNotFoundError(f"missing AnyAudio bank layer: {path}")
        data, rate = sf.read(path, dtype="float32", always_2d=True)
        if rate != RATE:
            raise ValueError(f"bank layer {name} is {rate} Hz, expected {RATE}")
        _CACHE[name] = data.astype(float) if data.shape[1] > 1 else data.mean(axis=1).astype(float)
    return _CACHE[name]


def clip(name, seconds, pitch=1.0, offset=0.0):
    """Read a window of a bank layer, resampled so it lasts ``seconds``."""
    source = layer(name)
    start = max(0, int(round(offset * RATE)))
    need = max(2, int(round(seconds * max(pitch, .05) * RATE)))
    segment = source[start:start + need]
    if len(segment) < 2:
        return np.zeros((1, 2)) if source.ndim == 2 else np.zeros(1)
    out_len = max(2, int(round(len(segment) / max(pitch, .05))))
    if source.ndim == 2:
        return np.column_stack([
            np.interp(np.linspace(0, len(segment) - 1, out_len),
                      np.arange(len(segment)), segment[:, c])
            for c in range(segment.shape[1])]).astype(float)
    return np.interp(np.linspace(0, len(segment) - 1, out_len),
                     np.arange(len(segment)), segment).astype(float)


def lowpass(signal, hz, order=2):
    """Zero-phase Butterworth-style magnitude low-pass; no circular wrap."""
    x = np.asarray(signal, dtype=float)
    if x.ndim == 2:
        return np.column_stack([lowpass(x[:, c], hz, order) for c in range(x.shape[1])])
    n = len(x)
    if n < 2:
        return x.copy()
    padded = np.pad(x, (0, min(n, int(.06 * RATE))))
    freqs = np.fft.rfftfreq(len(padded), 1 / RATE)
    spectrum = np.fft.rfft(padded) / (1 + (freqs / hz) ** (2 * order))
    return np.fft.irfft(spectrum, len(padded))[:n]


def fade(signal, fade_in=0.002, fade_out=0.03):
    x = np.array(signal, dtype=float, copy=True)
    n = len(x)
    fi = min(n // 2, max(0, int(fade_in * RATE)))
    fo = min(n // 2, max(0, int(fade_out * RATE)))
    if fi > 1:
        ramp = .5 - .5 * np.cos(np.linspace(0, np.pi, fi))
        x[:fi] *= ramp if x.ndim == 1 else ramp[:, None]
    if fo > 1:
        ramp = .5 + .5 * np.cos(np.linspace(0, np.pi, fo))
        x[-fo:] *= ramp if x.ndim == 1 else ramp[:, None]
    return x


def place(mix, signal, at, gain=1.0):
    start = max(0, int(round(at * RATE)))
    if not len(signal):
        return mix
    end = start + len(signal)
    if end > len(mix):
        mix = np.pad(mix, (0, end - len(mix)))
    mix[start:end] += signal * gain
    return mix
