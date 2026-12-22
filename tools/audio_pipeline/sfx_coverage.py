"""Coverage audit for the SinCrown sound catalog and theme system."""
import argparse
import ast
import json
import sys
import wave
from pathlib import Path

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio_pipeline import sfx_catalog, sfx_rework, sfx_themes

BUILDER = Path(__file__).with_name("sfx_builder.py")
REWORK_EXCLUSION_BASELINE = ({"ambient"}, {"AMBIENT", "BOSS", "SOVEREIGN", "MOLOCH"})
REWORK_EVENT_BASELINE = 69


def inline_partials(path=BUILDER):
    """Return lines where sfx_builder passes a literal partial table to additive()."""
    tree = ast.parse(Path(path).read_text(encoding="utf-8"))
    found = []
    for node in ast.walk(tree):
        if (isinstance(node, ast.Call) and isinstance(node.func, ast.Name)
                and node.func.id == "additive"):
            if any(isinstance(arg, (ast.List, ast.Tuple)) for arg in node.args[1:]):
                found.append(node.lineno)
    return sorted(found)


def audit(events, sounds_dir, builder_path=BUILDER):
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

    used_themes = set()
    for event, record in catalog.items():
        if record["group"] not in sfx_catalog.CATALOG:
            errors.append(f"{event}: unknown group {record['group']}")
        for theme in record["themes"]:
            used_themes.add(theme)
            if theme not in sfx_themes.THEMES:
                errors.append(f"{event}: theme {theme} is not defined in sfx_themes.THEMES")
    unused = sorted(set(sfx_themes.THEMES) - used_themes)
    if unused:
        errors.append("themes without a catalog event: " + ", ".join(unused))
    for theme, value in sfx_themes.THEMES.items():
        if not isinstance(value, dict) or not value:
            errors.append(f"theme {theme} must be a non-empty dict of motif settings")
    expected_profiles = set(sfx_themes.THEMES) - set(sfx_rework.EXCLUDED_THEMES)
    if set(sfx_rework.PROFILES) != expected_profiles:
        errors.append("sfx_rework.PROFILES must cover every non-excluded theme: "
                      + ", ".join(sorted(set(sfx_rework.PROFILES) ^ expected_profiles)))
    if ((set(sfx_rework.EXCLUDED_GROUPS), set(sfx_rework.EXCLUDED_THEMES)) != REWORK_EXCLUSION_BASELINE
            or len(sfx_rework.reworked_events()) != REWORK_EVENT_BASELINE):
        errors.append(f"rework scope baseline changed: expected {REWORK_EVENT_BASELINE} events "
                      f"excluding {sorted(REWORK_EXCLUSION_BASELINE[0])} + {sorted(REWORK_EXCLUSION_BASELINE[1])}")
    for name in sorted(set(sfx_rework.EXACT_OVERRIDES) - set(catalog)):
        errors.append(f"exact rework override targets an unknown event: {name}")
    for prefix, _ in sfx_rework.PREFIX_OVERRIDES:
        if not any(event.startswith(prefix) and sfx_rework.applies(event) for event in catalog):
            errors.append(f"prefix rework override matches no reworked event: {prefix}")
    required_layers = set()
    for event in catalog:
        if not sfx_rework.applies(event):
            continue
        try:
            profile = sfx_rework.profile_for(event)
        except (KeyError, StopIteration, TypeError) as exc:
            errors.append(f"{event}: no rework profile ({exc})")
            continue
        if profile.get("lead"):
            required_layers.add(profile["lead"][0])
        for name, seconds, gain in profile.get("accents", ()):
            required_layers.add(name)
            if seconds <= 0 or gain <= 0:
                errors.append(f"{event}: invalid rework accent {name}")
    bank = sfx_rework.BANK
    manifest_path = bank / "manifest.json"
    bank_ids = set()
    if manifest_path.exists():
        manifest_layers = json.loads(manifest_path.read_text(encoding="utf-8"))["layers"]
        bank_ids = {item["id"] for item in manifest_layers}
        if len(bank_ids) != len(manifest_layers):
            errors.append("AnyAudio bank manifest has duplicate layer ids")
        for item in manifest_layers:
            layer_path = bank / f"{item['id']}.wav"
            if not layer_path.exists():
                errors.append(f"manifest layer has no WAV: {item['id']}")
                continue
            with wave.open(str(layer_path), "rb") as audio:
                if (audio.getnchannels(), audio.getframerate(), audio.getsampwidth()) != (1, 44100, 2):
                    errors.append(f"{item['id']}: expected 44.1 kHz 16-bit mono WAV")
        wavs = {path.stem for path in bank.glob("*.wav")}
        if wavs != bank_ids:
            errors.append("AnyAudio bank WAVs and manifest layers differ: "
                          + ", ".join(sorted(wavs ^ bank_ids)))
    else:
        errors.append("AnyAudio bank manifest is missing")
    for name in sorted(required_layers):
        if not (bank / f"{name}.wav").exists() or name not in bank_ids:
            errors.append(f"missing AnyAudio bank layer: {name}")

    for line in inline_partials(builder_path):
        errors.append(f"sfx_builder.py:{line}: inline partial table; move it into sfx_themes")
    return errors


def summary(events):
    return (f"{len(sfx_catalog.EVENTS)} events, {len(sfx_catalog.GROUPS)} usage groups, "
            f"{len(sfx_themes.THEMES)} themes, {sum(len(spec.get('sounds', ())) for spec in events.values())} files, "
            f"{len(sfx_rework.reworked_events())} AnyAudio-reworked")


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
