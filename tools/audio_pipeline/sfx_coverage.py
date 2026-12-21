"""Coverage audit for the SinCrown sound catalog and theme system."""
import argparse
import ast
import json
import sys
from pathlib import Path

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audio_pipeline import sfx_catalog, sfx_themes

BUILDER = Path(__file__).with_name("sfx_builder.py")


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

    for line in inline_partials(builder_path):
        errors.append(f"sfx_builder.py:{line}: inline partial table; move it into sfx_themes")
    return errors


def summary(events):
    return (f"{len(sfx_catalog.EVENTS)} events, {len(sfx_catalog.GROUPS)} usage groups, "
            f"{len(sfx_themes.THEMES)} themes, {sum(len(spec.get('sounds', ())) for spec in events.values())} files")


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
