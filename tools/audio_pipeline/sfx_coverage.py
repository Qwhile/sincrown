"""Coverage audit for the SinCrown sound catalog and theme system."""
import argparse
import json
import sys
from pathlib import Path

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio_pipeline import sfx_catalog, foley_mix
from audio_pipeline.sfx_builder import check_ogg
from hashlib import sha256
import numpy as np


def audit(events, sounds_dir):
    """Return a list of coverage problems; an empty list means the system is complete."""
    errors = []
    catalog = sfx_catalog.EVENTS
    sounds_dir = Path(sounds_dir)

    missing = sorted(set(events) - set(catalog))
    extra = sorted(set(catalog) - set(events))
    if missing:
        errors.append("events missing from sfx_catalog: " + ", ".join(missing))
    if extra:
        errors.append("catalog events missing from sounds.json: " + ", ".join(extra))

    expected = set()
    for event, spec in events.items():
        for entry in spec.get("sounds", ()):
            name = entry if isinstance(entry, str) else entry.get("name")
            if isinstance(name, str):
                expected.add(name.split(":")[-1] + ".ogg")
    actual = {path.name for path in sounds_dir.glob("*.ogg")}
    if expected - actual:
        errors.append("registered samples without a file: " + ", ".join(sorted(expected - actual)))
    if actual - expected:
        errors.append("sample files without a registered event: " + ", ".join(sorted(actual - expected)))

    foley_mix.verify_bank()
    recipes = list(foley_mix.cues())
    if len(recipes) != len(catalog) or {row[0] for row in recipes} != set(catalog):
        errors.append("cues.tsv and event catalog differ")
    for name, frames, first, layers, _, _ in recipes:
        loop = foley_mix.is_loop(name)
        if len(layers) != 2 or any(k not in (foley_mix.SOURCES if loop else foley_mix.TAKES) for k in layers):
            errors.append(f"{name}: invalid mix recipe")
        hashes = set()
        for entry in events.get(name, {}).get('sounds', []):
            ref = entry if isinstance(entry, str) else entry['name']
            path = sounds_dir / (ref.split(':')[-1] + '.ogg')
            if not path.exists():
                continue
            pcm = check_ogg(path)
            if pcm.shape != (frames, 2 if loop else 1) or np.abs(pcm).max() >= 1 or foley_mix.rms(pcm) < .01:
                errors.append(f"{path}: duration, channels or level out of range")
            hashes.add(sha256(pcm).digest())
        if len(hashes) < 3:
            errors.append(f"{name}: expected three distinct decoded takes")
    return errors


def summary(events):
    return (f"{len(events)} events, {sum(len(s['sounds']) for s in events.values())} files, "
            f"{len(foley_mix.SOURCES)} CC0 samples")


def main():
    assets = Path(__file__).resolve().parents[2] / "src/main/resources/assets/sincrown"
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assets", type=Path, default=assets)
    args = parser.parse_args()
    events = json.loads((args.assets / "sounds.json").read_text(encoding="utf-8"))
    errors = audit(events, args.assets / "sounds")
    if errors:
        raise SystemExit("Sound coverage failed:\n" + "\n".join(errors))
    print("PASS sound coverage:", summary(events))


if __name__ == "__main__":
    main()
