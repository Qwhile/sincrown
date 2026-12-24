"""Low-level DSP primitives shared by SinCrown sound cues and family motifs."""
from math import pi, tau

import numpy as np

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
