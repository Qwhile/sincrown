"""Single entry point for all shipping assets + optional isolated pipeline acceptance."""
import argparse

from art_pipeline.common import ASSETS, PREVIEWS, save_png
from art_pipeline import treasury_mobs, treasury_art, altar, gothic, seals, envy, greed, reflections, rift_mobs, structure_builder, rift_art, sanctum
from art_pipeline import slumber_art, slumber_mobs, slumber_boss
from art_pipeline import garden_art, garden_mobs, garden_structures, asmodeus, lucifer
from art_pipeline import banquet_art, banquet_mobs, banquet_boss, sin_seed_rupture
from art_pipeline import combat_preview, gluttony, pride, lust, sloth, treasury_boss, wrath, fissure_art, fissure_mobs, fissure_boss
from art_pipeline.pixel_art import icon
from art_pipeline.preview_renderer import sheet
from audio_pipeline import sfx_builder
from verify_assets import verify


def build():
    textures = []
    for name in ("sin_relic", "sin_mark"):
        path = ASSETS / "textures/slot" / f"{name}.png"
        save_png(icon(name), path)
        textures.append(path)
    sheet(textures, PREVIEWS / "icons.png", columns=3)
    from art_pipeline import training_dummy
    training_dummy.build()
    altar.build()
    seals.build()
    gothic.build()
    envy.build()
    greed.build()
    wrath.build()
    gluttony.build()
    sloth.build()
    lust.build()
    pride.build()
    gothic.path_preview()
    slumber_art.build()
    slumber_mobs.build()
    slumber_boss.build()
    combat_preview.build()
    from art_pipeline import vfx_preview
    vfx_preview.build()
    reflections.build()
    rift_mobs.build()
    sanctum.build()
    structure_builder.build()
    from art_pipeline import firmament_art, firmament_mobs, firmament_structures
    firmament_art.build()
    firmament_mobs.build()
    firmament_structures.build()
    garden_art.build()
    garden_mobs.build()
    asmodeus.build()
    lucifer.build()
    garden_structures.build()
    rift_art.build()
    treasury_art.build()
    treasury_mobs.build()
    treasury_boss.build()
    fissure_art.build()
    fissure_mobs.build()
    fissure_boss.build()
    banquet_art.build()
    from art_pipeline import sky_masonry
    sky_masonry.build()
    banquet_mobs.build()
    banquet_boss.build()
    sin_seed_rupture.build()
    sfx_builder.build()
    print("PASS release:", verify())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true", help="also run non-shipping asset fixtures")
    args = parser.parse_args()
    # Coverage fixtures audit the shipping catalog; generate it before checking it.
    build()
    if args.self_test:
        from self_test import run
        run()
