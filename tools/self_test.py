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
from verify_assets import (check_asmodeus_motion, check_belphegor_motion, check_jar,
                           release_jar, release_version, verify)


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


def realm_audio_test(events, prefix, keys):
    expected = {prefix + "_" + key for key in ("ambient ambient_addition " + keys).split()}
    assert expected == set(sfx_catalog.events_in(themes=(prefix.upper(),)))
    assert expected == {name for name in events if name.startswith(prefix + "_")}
    for name in expected:
        assert not sfx_rework.applies(name), f"{name} must stay fully synthesized"
        assert events[name]["subtitle"] == "subtitles.sincrown." + name
        samples = events[name]["sounds"]
        loop = name == prefix + "_ambient"
        variants = 2 if name == prefix + "_ambient_addition" else 1
        assert len(samples) == variants
        for i, sample in enumerate(samples, 1):
            key = name if variants == 1 else f"{name}_{i}"
            entry = {"name": sample} if isinstance(sample, str) else sample
            assert entry["name"] == "sincrown:" + key and entry.get("stream", False) is loop
            pcm = sfx_builder.check_ogg(ASSETS / "sounds" / f"{key}.ogg")
            assert np.abs(pcm).max() < 1 and sfx_builder.rms(pcm) > .01
            if loop:
                assert pcm.shape == (32*sfx_builder.RATE, 2)
            else:
                assert pcm.shape[1] == 1
                if name in ("firmament_charge", "firmament_chant"):
                    assert len(pcm) == (24 if name.endswith("charge") else 20) * sfx_builder.RATE // 20
                if name.startswith("garden_"):
                    assert np.abs(pcm[0, 0]) < .015, f"{name}: abrupt attack"
                    ticks = {"garden_dancer_charge": 16, "garden_dancer_dash": 6,
                             "garden_siren_cast": 24, "garden_interrupt": 16}.get(name)
                    if ticks:
                        assert len(pcm) == ticks * sfx_builder.RATE // 20, name


def lucifer_audio_test(events):
    cues = set(sfx_catalog.events_in(groups=("lucifer",), themes=("LUCIFER",)))
    assert len(cues) == 12 and cues == {key for key in events if key.startswith("lucifer_")}
    ticks = {"lucifer_sweep": 60, "lucifer_imbalance": 50, "lucifer_judgment": 30, "lucifer_skyfall": 30}
    for name in cues:
        assert not sfx_rework.applies(name)
        assert events[name] == {"subtitle": "subtitles.sincrown." + name, "sounds": ["sincrown:" + name]}
        pcm = sfx_builder.check_ogg(ASSETS / "sounds" / f"{name}.ogg")
        assert pcm.shape[1] == 1 and np.abs(pcm).max() < 1 and sfx_builder.rms(pcm) > .01, name
        assert abs(pcm[0, 0]) < .015, f"{name}: abrupt attack"
        if name in ticks:
            assert len(pcm) == ticks[name] * sfx_builder.RATE // 20, name


def asmodeus_audio_test(events):
    cues = set(sfx_catalog.events_in(groups=("asmodeus",), themes=("ASMODEUS",)))
    assert len(cues) == 12 and cues == {key for key in events if key.startswith("asmodeus_")}
    ticks = {"asmodeus_waltz": 60, "asmodeus_bow": 50, "asmodeus_strangle": 30, "asmodeus_curtain": 30}
    for name in cues:
        assert not sfx_rework.applies(name)
        assert events[name] == {"subtitle": "subtitles.sincrown." + name, "sounds": ["sincrown:" + name]}
        pcm = sfx_builder.check_ogg(ASSETS / "sounds" / f"{name}.ogg")
        assert pcm.shape[1] == 1 and np.abs(pcm).max() < 1 and sfx_builder.rms(pcm) > .01, name
        assert abs(pcm[0, 0]) < .015, f"{name}: abrupt attack"
        if name in ticks:
            assert len(pcm) == ticks[name] * sfx_builder.RATE // 20, name
        if name == "asmodeus_waltz":
            # The loudest transient in each bar must hit the first lunge tick.
            for bar in pcm.reshape(3, sfx_builder.RATE):
                assert np.argmax(np.abs(bar)) * 20 // sfx_builder.RATE == 15


def asmodeus_motion_test(root):
    # Inject a bad key between authoring frames into the disposable tree only.
    assets = root / "theater"
    for mob in ("asmodeus", "puppet_decoy", "scent_censer"):
        for path in (f"geo/{mob}.geo.json", f"animations/{mob}.animation.json"):
            write_json(assets / path, read_json(ASSETS / path))
    check_asmodeus_motion(assets)
    path = assets / "animations/asmodeus.animation.json"
    motion = read_json(path)
    idle = motion["animations"]["animation.asmodeus.idle"]["bones"]
    idle.setdefault("root", {}).setdefault("position", {})["0.05"] = [0, -30, 0]
    write_json(path, motion)
    expect_failure(lambda: check_asmodeus_motion(assets), "idle tick 1: floor")


def belphegor_test(root):
    assets = root / "motion"
    for mob in ("slumber_lord_belphegor", "waking_core", "proxy_anchor"):
        for path in (f"geo/{mob}.geo.json", f"animations/{mob}.animation.json"):
            write_json(assets / path, read_json(ASSETS / path))
    check_belphegor_motion(assets)
    path = assets / "animations/slumber_lord_belphegor.animation.json"
    motion = read_json(path)
    idle = motion["animations"]["animation.slumber_lord_belphegor.idle"]["bones"]
    # A single bad tick between the generator's 10 Hz keyframes must fail in this tree only.
    idle["root"]["position"]["0.05"] = [0, -10, 0]
    write_json(path, motion)
    expect_failure(lambda: check_belphegor_motion(assets), "idle tick 1: floor")
    del idle["root"]["position"]["0.05"]
    idle["crown"] = {"position": {"0.0": [0, 0, 22]}}
    write_json(path, motion)
    expect_failure(lambda: check_belphegor_motion(assets), "gap head/crown")


def release_test(root):
    from zipfile import ZipFile

    libs = root / "libs"
    libs.mkdir()
    pattern = libs / "sincrown-*.jar"
    stale = libs / "sincrown-old.jar"
    stale.touch()
    version = release_version()
    current = libs / f"sincrown-{version}.jar"
    (libs / f"sincrown-{version}-sources.jar").touch()
    expect_failure(lambda: release_jar([pattern]), "expected one current release")
    with ZipFile(current, "w") as archive:
        archive.writestr("META-INF/neoforge.mods.toml", '[[mods]]\nmodId="sincrown"\nversion="old"')
    assert release_jar([pattern]) == release_jar([current, stale]) == current
    expect_failure(lambda: release_jar([current, current]), "expected one current release")
    expect_failure(lambda: check_jar(current, root / "resources"), "wrong JAR mod ID or version")


def run(game_test=False):
    sandbox = (ROOT / "build").resolve()
    assert sandbox.parent == ROOT.resolve()
    sandbox.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="sincrown-assets-", dir=sandbox) as folder:
        root = Path(folder).resolve()
        assert root.parent == sandbox
        assets = root / "resources/assets/sincrown"
        java = root / "java"
        release_test(root)
        belphegor_test(root)
        asmodeus_motion_test(root)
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
        assert len(project_events) == 243 and len(list((ASSETS / "sounds").glob("*.ogg"))) == 255
        assert len(sfx_catalog.events_in(groups=("gluttony",), themes=("GLUTTONY",))) == 14
        for cue in ("charge_crush", "trample_step", "impact_crater", "meteor_impact", "meteor_fall"):
            ev = "gluttony_" + cue
            assert not sfx_rework.applies(ev) and len(project_events[ev]["sounds"]) == 2
            assert project_events[ev]["subtitle"] == "subtitles.sincrown." + ev
            for entry in project_events[ev]["sounds"]:
                ref = entry if isinstance(entry, str) else entry["name"]
                pcm = sfx_builder.check_ogg(ASSETS / "sounds" / f"{ref.split(':')[1]}.ogg")
                assert pcm.shape[1] == 1 and np.abs(pcm).max() < 1 and sfx_builder.rms(pcm) > .02
        asmodeus_audio_test(project_events)
        lucifer_audio_test(project_events)
        boss_cues = set(sfx_catalog.events_in(groups=("belphegor",), themes=("BELPHEGOR",)))
        assert len(boss_cues) == 12 and boss_cues == {key for key in project_events if key.startswith("belphegor_")}
        realm_audio_test(project_events, "slumber",
                         "cloud lift keeper_wind keeper_slam keeper_break weaver_cast bubble_pop resonance")
        realm_audio_test(project_events, "firmament", "open travel guide seal charge cleave stun chant ray burst")
        realm_audio_test(project_events, "garden",
                         "open travel guide seal dancer_charge dancer_dash dancer_stun siren_cast siren_shot snare interrupt")
        assert len(sfx_rework.reworked_events()) == 117
        lust = sfx_catalog.events_in(groups=("lust",), themes=("LUST",))
        assert len(lust) == 11 and all(sfx_rework.applies(name) for name in lust)
        sloth = sfx_catalog.events_in(groups=("sloth",), themes=("SLOTH",))
        assert len(sloth) == 16 and all(sfx_rework.applies(name) for name in sloth)
        for name in (*sloth, *lust):
            assert project_events[name]["sounds"] == ["sincrown:" + name]
            pcm = sfx_builder.check_ogg(ASSETS / "sounds" / f"{name}.ogg")
            assert pcm.shape[1] == 1 and np.abs(pcm).max() < 1 and sfx_builder.rms(pcm) > .01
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
        print("PASS rejected: wrong or ambiguous release, Belphegor floor/joint errors, Asmodeus tick-1 floor error, "
              "UV errors, corrupt/missing audio, missing textures, language drift, "
              "malformed JSON, orphan animation and common-side client reference")
    assert not root.exists(), "temporary files left behind"


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--game-test", action="store_true", help="load the temporary rig with NeoForge and GeckoLib")
    run(parser.parse_args().game_test)
