"""Render a black-screen audition video for SinCrown sound events.

Usage:
    python tools/audio_pipeline/sfx_showcase.py
    python tools/audio_pipeline/sfx_showcase.py --group skill_ui
    python tools/audio_pipeline/sfx_showcase.py --family SKILL_UI
    python tools/audio_pipeline/sfx_showcase.py --list

The subtitle shows the original global number, event/sample name and Chinese
subtitle.  Filtered videos keep the global numbers so they cross-reference the
full showcase.  Use --output to choose the mp4 path.
"""
import argparse
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import wave

import numpy as np
from PIL import Image, ImageDraw, ImageFont

try:
    import imageio_ffmpeg
except ImportError:
    try:
        import site
        sys.path.append(site.getusersitepackages())
        import imageio_ffmpeg
    except ImportError:
        imageio_ffmpeg = None

if __name__ == "__main__":
    sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
from audio_pipeline import sfx_catalog, sfx_rework, sfx_themes

ROOT = pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/sincrown"
W, H = 1280, 720
FPS = 25
RATE = 44_100
RED = (178, 0, 0)


def pick_font(candidates, label):
    for candidate in candidates:
        path = pathlib.Path(candidate)
        if path.exists():
            return str(path)
    raise FileNotFoundError(f"no {label} font found; tried: {candidates}")


def ffmpeg_exe():
    if imageio_ffmpeg is not None:
        return imageio_ffmpeg.get_ffmpeg_exe()
    executable = shutil.which("ffmpeg")
    if executable:
        return executable
    raise SystemExit("ffmpeg not found; install imageio-ffmpeg or put ffmpeg on PATH")


FONT_CN = pick_font([
    r"C:\Windows\Fonts\msyhbd.ttc",
    r"C:\Windows\Fonts\NotoSansSC-VF.ttf",
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc",
    "/System/Library/Fonts/PingFang.ttc",
], "Chinese")
FONT_EN = pick_font([
    r"C:\Windows\Fonts\consolab.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf",
    "/System/Library/Fonts/Menlo.ttc",
], "Latin")


def fit_font(draw, text, path, max_size, min_size, max_w):
    for size in range(max_size, min_size - 1, -2):
        font = ImageFont.truetype(path, size)
        if draw.textlength(text, font=font) <= max_w:
            return font
    return ImageFont.truetype(path, min_size)


def make_frame(number, name, zh, path):
    img = Image.new("RGB", (W, H), (0, 0, 0))
    d = ImageDraw.Draw(img)
    num_font = ImageFont.truetype(FONT_EN, 54)
    num_text = f"#{number:03d}"
    name_font = fit_font(d, name, FONT_EN, 88, 30, W - 140)
    zh_font = fit_font(d, zh, FONT_CN, 132, 36, W - 120)
    h_num = num_font.getbbox(num_text)[3] - num_font.getbbox(num_text)[1]
    h_name = name_font.getbbox(name)[3] - name_font.getbbox(name)[1]
    h_zh = zh_font.getbbox(zh)[3] - zh_font.getbbox(zh)[1]
    gap1, gap2 = 38, 44
    total = h_num + gap1 + h_name + gap2 + h_zh
    y = (H - total) / 2
    d.text((W / 2, y + h_num / 2), num_text, font=num_font, fill=RED, anchor="mm")
    y += h_num + gap1
    d.text((W / 2, y + h_name / 2), name, font=name_font, fill=RED, anchor="mm")
    y += h_name + gap2
    d.text((W / 2, y + h_zh / 2), zh, font=zh_font, fill=RED, anchor="mm")
    img.save(path)


def decode(path):
    exe = ffmpeg_exe()
    result = subprocess.run(
        [exe, "-v", "error", "-i", str(path), "-f", "f32le", "-ac", "2", "-ar", str(RATE), "-"],
        capture_output=True, check=True,
    )
    return np.frombuffer(result.stdout, dtype=np.float32).reshape(-1, 2).copy()


def sound_items():
    sounds = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    zh_table = json.loads((ASSETS / "lang/zh_cn.json").read_text(encoding="utf-8"))
    items = []
    number = 0
    for event, meta in sounds.items():
        for sample in meta["sounds"]:
            number += 1
            key = (sample["name"] if isinstance(sample, dict) else sample).split(":")[-1]
            items.append({
                "number": number, "event": event, "key": key,
                "zh": zh_table.get("subtitles.sincrown." + event, ""),
                "path": ASSETS / "sounds" / f"{key}.ogg",
            })
    return items


def split_values(values):
    result = []
    for value in values or ():
        result.extend(part.strip() for part in value.split(",") if part.strip())
    return result


def select_items(items, groups, families, events, scope="all"):
    groups = {value.lower() for value in groups}
    families = {value.upper() for value in families}
    events = {value.lower() for value in events}
    if groups - {group.lower() for group in sfx_catalog.GROUPS}:
        raise SystemExit("unknown group(s): " + ", ".join(sorted(groups - {g.lower() for g in sfx_catalog.GROUPS})))
    known_themes = {name.upper() for name in sfx_themes.THEMES}
    if families - known_themes:
        raise SystemExit("unknown family/themes: " + ", ".join(sorted(families - known_themes)))
    known_events = {item["event"].lower() for item in items}
    if events - known_events:
        raise SystemExit("unknown event(s): " + ", ".join(sorted(events - known_events)))
    selected = []
    for item in items:
        record = sfx_catalog.EVENTS.get(item["event"])
        if record is None:
            continue
        if scope == "reworked" and not sfx_rework.applies(item["event"]):
            continue
        if scope == "unchanged" and sfx_rework.applies(item["event"]):
            continue
        if groups and record["group"].lower() not in groups:
            continue
        if families and not families.intersection(theme.upper() for theme in record["themes"]):
            continue
        if events and item["event"].lower() not in events:
            continue
        selected.append(item)
    return selected


def highlight_items(items):
    """Return the three decision cues in their global-number order."""
    wanted = {"envy_overload_burst", "mirror_sentinel_idle", "mirror_sentinel_hurt"}
    return [item for item in items if item["event"] in wanted]


def list_catalog():
    print("usage groups:")
    for group, events in sfx_catalog.CATALOG.items():
        themes = sorted({theme for record in events.values() for theme in record})
        print(f"  {group:12s} {len(events):2d} events  themes: {', '.join(themes)}")
    print("theme families:")
    for theme in sfx_catalog.THEME_NAMES:
        count = sum(1 for record in sfx_catalog.EVENTS.values() if theme in record["themes"])
        print(f"  {theme:12s} {count:2d} events")


def safe_suffix(values):
    return "_".join(re.sub(r"[^A-Za-z0-9_-]", "-", value) for value in values)


def render(items, output, gap=.5):
    if not items:
        raise SystemExit("no sound events matched the filter")
    with tempfile.TemporaryDirectory(prefix="sfx_showcase_") as folder:
        tmp = pathlib.Path(folder)
        concat_lines = []
        audio_parts = []
        silence = np.zeros((int(gap * RATE), 2), dtype=np.float32)
        total = 0.0
        for i, item in enumerate(items, 1):
            png = tmp / f"{i:03d}.png"
            make_frame(item["number"], item["key"], item["zh"], png)
            pcm = decode(item["path"])
            duration = len(pcm) / RATE
            concat_lines.append((png, duration + (gap if i < len(items) else 0)))
            audio_parts.append(pcm)
            if i < len(items):
                audio_parts.append(silence)
            total += duration + (gap if i < len(items) else 0)
            print(f"{item['number']:3d} {item['key']:36s} {duration:6.2f}s  {item['zh']}", flush=True)
        audio = np.concatenate(audio_parts, axis=0)
        peak = float(np.max(np.abs(audio))) if len(audio) else 0.0
        if peak > .98:
            audio *= .98 / peak
        wav_path = tmp / "audio.wav"
        with wave.open(str(wav_path), "wb") as handle:
            handle.setnchannels(2)
            handle.setsampwidth(2)
            handle.setframerate(RATE)
            handle.writeframes((np.clip(audio, -1, 1) * 32767).astype("<i2").tobytes())
        frame_list = tmp / "frames.txt"
        lines = []
        for png, duration in concat_lines:
            lines.append("file '" + png.as_posix() + "'")
            lines.append(f"duration {duration:.4f}")
        lines.append("file '" + concat_lines[-1][0].as_posix() + "'")
        frame_list.write_text("\n".join(lines) + "\n", encoding="utf-8")
        exe = ffmpeg_exe()
        output.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run([
            exe, "-y", "-v", "error", "-f", "concat", "-safe", "0",
            "-i", str(frame_list), "-i", str(wav_path),
            "-vf", f"fps={FPS},format=yuv420p",
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "32",
            "-c:a", "aac", "-b:a", "96k", "-movflags", "+faststart",
            "-shortest", str(output),
        ], check=True)
    print(f"wrote {output} ({output.stat().st_size} bytes, {total:.2f} s)")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--group", action="append", help="usage group(s), repeat or comma-separate, e.g. skill_ui")
    parser.add_argument("--family", action="append", help="theme family/families, e.g. SKILL_UI or ENVY")
    parser.add_argument("--event", action="append", help="exact event name(s), repeat or comma-separate")
    parser.add_argument("--scope", choices=("all", "reworked", "unchanged"), default="all",
                        help="all events, only the AnyAudio-reworked events, or only the untouched ones")
    parser.add_argument("--highlight", action="store_true",
                        help="render the three decision cues: #011 envy_overload_burst, #021 mirror_sentinel_idle and #022 mirror_sentinel_hurt")
    parser.add_argument("--output", type=pathlib.Path, help="output mp4 path")
    parser.add_argument("--gap", type=float, default=.5, help="silence between sounds in seconds (default .5)")
    parser.add_argument("--list", action="store_true", help="list usage groups and theme families")
    args = parser.parse_args()
    if args.list:
        list_catalog()
        return
    groups = split_values(args.group)
    families = split_values(args.family)
    events = split_values(args.event)
    items = select_items(sound_items(), groups, families, events, args.scope)
    if args.highlight:
        if groups or families or events:
            raise SystemExit("--highlight cannot be combined with --group/--family/--event")
        items = highlight_items(items)
    if args.output:
        output = args.output if args.output.is_absolute() else ROOT / args.output
    elif args.highlight:
        output = ROOT / "outputs" / "sincrown_sfx_showcase_highlight_011_021_022.mp4"
    elif groups or families or events or args.scope != "all":
        parts = []
        if args.scope != "all":
            parts.append("scope_" + args.scope)
        if groups:
            parts.append("group_" + safe_suffix(groups))
        if families:
            parts.append("family_" + safe_suffix(families))
        if events:
            parts.append("event_" + safe_suffix(events))
        output = ROOT / "outputs" / ("sincrown_sfx_showcase_" + "_".join(parts) + ".mp4")
    else:
        output = ROOT / "outputs" / "sincrown_sfx_showcase.mp4"
    print(f"selected {len(items)} sample(s) from {len({item['event'] for item in items})} event(s)")
    render(items, output, args.gap)


if __name__ == "__main__":
    main()
