"""Render the procedural combat meshes without launching Minecraft."""
from pathlib import Path
import shutil
import subprocess
import tempfile
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]


def build():
    compiler = Path(shutil.which('javac') or 'javac').resolve()
    source = ROOT / 'src/main/java/com/sincrown/client/vfx/VfxTimeline.java'
    (ROOT / 'tools/previews').mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run([compiler, '--release', '21', '-d', classes, source, source.with_name('Apotheosis.java'), source.with_name('PathArt.java'),
                        Path(__file__).with_name('VfxPreview.java'), Path(__file__).with_name('UltimatePreview.java')], check=True)
        subprocess.run([compiler.with_name('java' + compiler.suffix), '-Djava.awt.headless=true',
                        '-cp', classes, 'VfxPreview'], cwd=ROOT, check=True)
        subprocess.run([compiler.with_name('java' + compiler.suffix), '-Djava.awt.headless=true',
                        '-cp', classes, 'UltimatePreview', classes], cwd=ROOT, check=True)
        frames = [Image.open(p).convert('RGB') for p in sorted(Path(classes).glob('*.png'))]
        frames[19].save(ROOT / 'tools/previews/ultimates.png')
        frames[0].save(ROOT / 'tools/previews/ultimates.webp', save_all=True, append_images=frames[1:],
                       duration=40, loop=0, quality=90, method=2)


if __name__ == '__main__':
    build()
