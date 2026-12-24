"""Integration tests run in a disposable resource tree; only review sheets survive."""
import argparse
import os
import subprocess
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image

from art_pipeline import anim_builder, pixel_art, preview_renderer
from art_pipeline.common import ASSETS, PREVIEWS, ROOT, read_json, save_png, write_json
from art_pipeline.geo_builder import pack_uv
from art_pipeline.reference import mirror_knight
from audio_pipeline import sfx_builder, sfx_catalog, sfx_coverage, sfx_rework
from verify_assets import verify


def expect_failure(operation, *fragments):
    try:
        operation()
    except ValueError as exc:
        if all(part in str(exc) for part in fragments):
            return
        raise
    raise AssertionError(f"validator accepted a broken fixture: {fragments}")


def rig_test(assets):
    model, *clips = mirror_knight()
    geo, base, glow = model.export(assets)
    anim = anim_builder.export(assets, model, *clips)
    assert Image.open(glow).getbbox(), "empty emissive texture"
    expect_failure(lambda: pack_uv([(16, 16, 16)] * 3, 64, 64), "exhausted")
    previews = []
    for clip, time in (("idle", .15), ("slash", .45)):
        image = preview_renderer.render(geo, base, glow, PREVIEWS / f"{clip}.png", anim,
                                        f"animation.{model.name}.{clip}", time)
        previews.append(np.array(image))
    assert np.count_nonzero(previews[0] != previews[1]) > 10000, "animation pose did not change"
    preview_renderer.sheet([base, glow], PREVIEWS / "atlas.png", 2)
    return geo


def pixel_test(assets):
    path = assets / "textures/block"
    frames = [pixel_art.stone(phase=i/8) for i in range(8)]
    pixel_art.sprite_strip(path / "rift.png", frames)
    assert len({f.tobytes() for f in frames}) == 8, "duplicate animation frames"
    tiles = Image.new("RGBA", (48, 48))
    for x, y in np.ndindex(3, 3):
        tiles.paste(frames[0], (16*x, 16*y))
    images = {"reliquary": pixel_art.icon("reliquary", 32), "rift_3x3": tiles,
              "gothic_frame": pixel_art.gothic_frame(68, 48)}
    for name, image in images.items():
        save_png(image, path / f"{name}.png")
    preview_renderer.sheet([path / f"{name}.png" for name in images], PREVIEWS / "materials.png", 3)
    write_json(assets / "models/block/rift.json",
               {"parent": "minecraft:block/cube_all", "textures": {"all": "sincrown:block/rift"}})


def run(game_test=False):
    sandbox = (ROOT / "build").resolve()
    assert sandbox.parent == ROOT.resolve()
    sandbox.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="sincrown-assets-", dir=sandbox) as folder:
        root = Path(folder).resolve()
        assert root.parent == sandbox
        assets = root / "resources/assets/sincrown"
        java = root / "java"
        geo = rig_test(assets)
        pixel_test(assets)
        mono = sfx_builder.mirror_cast()
        stereo = np.column_stack((mono, np.roll(mono, 83)))
        sfx_builder.publish(assets, "fixture", stereo, "镜鸣", "Mirror chimes")
        ogg = assets / "sounds/fixture.ogg"
        assert sfx_builder.check_ogg(ogg).shape == stereo.shape
        # Family themes must actually drive the cue bodies, not just sit beside them.
        themes = sfx_builder.sfx_themes
        click = sfx_builder.ui_click()
        click_layers = themes.SKILL_UI["click_layers"]
        try:
            themes.SKILL_UI["click_layers"] = (
                ("skill_stone_thud", 1.0, .6, 0.0, 1.0, 0.0, 900),)
            assert not np.array_equal(click, sfx_builder.ui_click())
        finally:
            themes.SKILL_UI["click_layers"] = click_layers
        assert np.array_equal(click, sfx_builder.ui_click())
        project_events = read_json(ASSETS / "sounds.json")
        assert not sfx_coverage.audit(project_events, ASSETS / "sounds")
        missing = dict(project_events)
        missing.pop("ui_click")
        assert any("catalog events missing from sounds.json" in error
                   for error in sfx_coverage.audit(missing, ASSETS / "sounds"))
        assert len(sfx_rework.reworked_events()) == 82
        assert sfx_rework.applies("greed_coin") and not sfx_rework.applies("boss_slash")
        assert all(not sfx_rework.applies(name) for name in
                   ("ui_skill_unlock", "ui_click", "greed_allocate", "stat_rise"))
        assert sfx_rework.applies("guide_milestone")
        assert not sfx_rework.applies("mirror_ambient") and not sfx_rework.applies("wrath_boss_death")
        motif_events = [event for event in sfx_rework.reworked_events()
                        if {"ENVY", "RIFT"}.intersection(sfx_catalog.EVENTS[event]["themes"])]
        assert len(motif_events) == 19
        assert all(any(name.startswith("envy_") or name == "plate_low"
                       for name, _, _ in sfx_rework.profile_for(event)["accents"])
                   for event in motif_events)
        layer_names = {path.stem for path in sfx_rework.BANK.glob("*.wav")}
        assert {"impact_drum", "plate_low", "envy_clav_tear", "envy_harpsi_high"} <= layer_names
        print("PASS fixtures:", verify(assets, java))
        if game_test:
            wrapper = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
            subprocess.run([str(wrapper), "runGameTestServer", "--no-daemon", "--console=plain"],
                           env={**os.environ, "SINCROWN_TEST_ASSETS": str(assets)}, cwd=ROOT, check=True)

        # Break several independent references. The validator must report all of them in one run.
        broken = read_json(geo)
        cubes = [cube for b in broken["minecraft:geometry"][0]["bones"] for cube in b.get("cubes", ())]
        cubes[1]["uv"] = cubes[0]["uv"]
        write_json(geo, broken)
        ogg.write_bytes(b"OggSnot-a-vorbis-stream")
        write_json(assets / "lang/en_us.json", {})
        (assets / "duplicate.json").write_text('{"name":"one","name":"two"}', encoding="utf-8")
        (assets / "nan.json").write_text('{"time":NaN}', encoding="utf-8")
        (assets / "animations/orphan.animation.json").write_text("{}", encoding="utf-8")
        (assets / "textures/block/rift.png").unlink()
        java.mkdir()
        (java / "Ref.java").write_text('import net.minecraft.client.Minecraft;\n'
                                      'String ref = "textures/entity/absent.png";', encoding="utf-8")
        expect_failure(lambda: verify(assets, java), "UV overlap", "fixture.ogg", "missing key",
                       "rift.png", "absent.png", "duplicate JSON key", "nonfinite JSON",
                       "orphan.geo.json", "client import in common code")
        ogg.unlink()
        expect_failure(lambda: verify(assets, java), "fixture.ogg")
        print("PASS rejected: UV errors, corrupt/missing audio, missing textures, language drift, "
              "malformed JSON, orphan animation and common-side client reference")
    assert not root.exists(), "temporary files left behind"


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--game-test", action="store_true", help="load the temporary rig with NeoForge and GeckoLib")
    run(parser.parse_args().game_test)
