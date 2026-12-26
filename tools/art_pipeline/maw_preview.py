"""Review the actual GLSL pair: ./gradlew previewBanquetSky [-PmawMotion]."""
import sys

import numpy as np
from PIL import Image

from .common import ROOT, PREVIEWS, save_png


def frame(name, size=(512, 512)):
    pixels = (ROOT / 'build/maw-preview' / f'{name}.rgba').read_bytes()
    return Image.frombytes('RGBA', size, pixels).transpose(Image.Transpose.FLIP_TOP_BOTTOM).convert('RGB')


def build(motion=False):
    frames = [frame(f'phase{i}') for i in range(9)]
    data = np.stack([np.asarray(im, dtype=np.int16) for im in frames])
    y, x = np.mgrid[:512, :512]
    radius = np.hypot(x - 255.5, y - 255.5) * np.tan(np.deg2rad(31)) / 256
    if data[:, radius < .018].mean() > 12 or data[:, (radius > .38) & (radius < .40)].mean() < 140:
        raise ValueError('Expected a dark throat and luminous rim')
    for name, mask in [('fangs', (.07 < radius) & (radius < .31)), ('corona', (.37 < radius) & (radius < .52))]:
        delta = np.abs(np.diff(data[:, mask], axis=0)).mean(axis=(1, 2))
        print(f'{name}: minimum quarter-cycle change {delta.min():.2f}/255')
        if delta.min() < 2:
            raise ValueError(f'Static {name}')
    seam = np.abs(data[-1] - data[0]).mean()
    print(f'15.2 s loop seam {seam:.4f}/255')
    if seam > 0.15:
        raise ValueError('Visible jump at loop boundary')
    board = Image.new('RGB', (1032, 1032), '#0A0D10')
    for i, im in enumerate(frames[:4]):
        board.paste(im, (520 * (i % 2), 520 * (i // 2)))
    save_png(board, PREVIEWS / 'banquet_maw_sheet.png')
    save_png(frame('wide', (1600, 900)), PREVIEWS / 'banquet_maw.png')
    save_png(frame('oblique', (960, 540)), PREVIEWS / 'banquet_maw_oblique.png')
    if motion:
        frame('motion0').save(PREVIEWS / 'banquet_maw.webp', save_all=True, duration=50, loop=0,
                              quality=88, method=4, append_images=[frame(f'motion{i}') for i in range(1, 304)])


if __name__ == '__main__':
    build('motion' in sys.argv)
