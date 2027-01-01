"""Fail on broken SinCrown resource references; external namespaces belong to their mods."""
import argparse
import json
import math
import re
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

from art_pipeline.common import ASSETS, ROOT, read_json
from art_pipeline.geo_builder import box_faces
from audio_pipeline.sfx_builder import RATE, check_ogg
from audio_pipeline import sfx_catalog, sfx_coverage


def require(ok, message):
    if not ok:
        raise ValueError(message)


def strict_json(path):
    def unique(pairs):
        result = {}
        for name, value in pairs:
            require(name not in result, f"duplicate JSON key: {name}")
            result[name] = value
        return result

    def finite(value):
        number = float(value)
        require(math.isfinite(number), f"nonfinite JSON number: {value}")
        return number

    obj = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique,
                     parse_constant=finite, parse_float=finite)
    require(isinstance(obj, dict), "expected JSON object")
    return obj


def vector(values, length=3, integer=False):
    return isinstance(values, list) and len(values) == length and all(
        type(n) is int or (not integer and type(n) is float and math.isfinite(n)) for n in values)


def check_geo(geo, texture, mask):
    model = read_json(geo)
    require(model["format_version"] == "1.12.0", "expected geometry 1.12.0")
    geometry, = model["minecraft:geometry"]
    desc = geometry["description"]
    require(desc["identifier"] == f"geometry.sincrown.{geo.name.removesuffix('.geo.json')}", "wrong rig ID")
    w, h = desc["texture_width"], desc["texture_height"]
    require(w == h and w in (64, 128), "invalid entity resolution")
    base, glow = [np.array(Image.open(p).convert("RGBA")) for p in (texture, mask)]
    require(base.shape == glow.shape == (h, w, 4), "atlas/glow dimensions")
    require(glow[:, :, 3].any(), "empty glow layer")
    require(not np.any((glow[:, :, 3] != 0) & (base[:, :, 3] == 0)), "glow outside texture")
    occupied = np.zeros((h, w), dtype=bool)
    bones = geometry["bones"]
    parents = {b["name"]: b.get("parent") for b in bones}
    require(len(parents) == len(bones), "duplicate bone")
    for bone in bones:
        require(isinstance(bone["name"], str) and bone["name"] and vector(bone["pivot"]), "bad bone")
        require("rotation" not in bone or vector(bone["rotation"]), "bad bone rotation")
        name, visited = bone["name"], set()
        while name is not None:
            require(name in parents and name not in visited, f"missing or cyclic bone: {name}")
            visited.add(name)
            name = parents[name]
        for cube in bone.get("cubes", ()):
            require(vector(cube["origin"]) and vector(cube["size"], integer=True) and min(cube["size"]) > 0
                    and vector(cube["uv"], 2, True), "bad cube geometry")
            for key in ("rotation", "pivot"):
                require(key not in cube or vector(cube[key]), f"invalid cube {key}")
            for x, y, dx, dy in box_faces(cube["size"], cube["uv"]).values():
                require(0 <= x < x+dx <= w and 0 <= y < y+dy <= h, "UV out of bounds")
                region = occupied[y:y+dy, x:x+dx]
                require(not region.any(), f"UV overlap at {x},{y}")
                region[:] = True
    require(occupied.any(), "empty geometry")
    return set(parents)


def check_animation(path, bones):
    data = read_json(path)
    require(data["format_version"] == "1.8.0" and data["animations"], "invalid animation")
    for key, clip in data["animations"].items():
        require(key.startswith("animation."+path.name.removesuffix(".animation.json")+"."),
                f"wrong animation prefix: {key}")
        require(type(clip["animation_length"]) in (float, int) and clip["animation_length"] > 0
                and type(clip["loop"]) is bool and clip["bones"], "empty clip or bad duration/loop")
        for name, tracks in clip["bones"].items():
            require(name in bones and tracks, f"unknown or empty bone: {name}")
            for key, frames in tracks.items():
                require(key in ("rotation", "position", "scale"), f"unknown channel: {key}")
                require(frames and len(set(map(float, frames))) == len(frames), "empty or duplicate frames")
                for time, values in frames.items():
                    require(0 <= float(time) <= clip["animation_length"], f"invalid time: {time}")
                    require(vector(values), "bad keyframe")


def strings(data):
    if isinstance(data, dict):
        for value in data.values():
            yield from strings(value)
    elif isinstance(data, list):
        for value in data:
            yield from strings(value)
    elif isinstance(data, str):
        yield data


def check_tree(path, tree, actions):
    nodes = tree["nodes"]
    require(isinstance(nodes, list), "expected node list")
    graph, positions, slots = {}, set(), set()
    for node in nodes:
        key = node["id"]
        require(re.fullmatch("[a-z0-9_]{1,64}", key) and key not in graph, f"bad or duplicate node {key}")
        require(re.fullmatch("[a-z0-9_]{1,64}", node["branch"]), f"{key}: invalid branch")
        xy = (node["x"], node["y"])
        require(all(type(p) is int and -2**31 <= p < 2**31 for p in xy) and xy not in positions,
                f"{key}: invalid or overlapping coordinates")
        positions.add(xy)
        for attr, low, high in (("rank", 1, 4), ("karma", 0, 2**31-1), ("cost", 0, 1000000),
                                ("slot", 0, 4), ("cooldown", 0, 72000), ("required_realms", 0, 6)):
            n = node.get(attr, 0) if attr in ("slot", "cooldown", "required_realms") else node[attr]
            require(type(n) is int and low <= n <= high, f"{key}: invalid {attr}")
        slot, action = node.get("slot", 0), node.get("action", "passive")
        if slot:
            require(slot not in slots and action in actions and node["cooldown"] > 0,
                    f"{key}: conflicting slot, missing action or cooldown")
            slots.add(slot)
        else:
            require(action == "passive", f"{key}: active skill without slot")
        parents = node["prerequisites"]
        require(isinstance(parents, list) and len(set(parents)) == len(parents), f"{key}: bad prerequisites")
        graph[key] = parents
        if path.stem in ("envy", "greed", "wrath", "gluttony", "sloth", "lust", "pride"):
            require(node["icon"] == f"sincrown:textures/skill/{key}.png", f"{key}: wrong icon")
    visited = set()

    def visit(key, trail):
        require(key in graph and key not in trail, f"unknown or cyclic prerequisite: {key}")
        if key not in visited:
            for parent in graph[key]:
                visit(parent, trail | {key})
            visited.add(key)

    for key in graph:
        visit(key, set())
    if path.stem == "envy":
        # The action registry also contains other paths. Only Envy's four casts belong in this tree.
        casts = {"chain_shatter": 1, "envy_phantom": 2, "pilfer_boon": 3, "omniscient_mimicry": 4}
        require(set(graph) == set(casts) | {"envy_awakening", "peering_eye", "strip_armor", "misfortune",
                                           "hatred", "catharsis", "rivalry", "last_reflection"},
                "missing Envy implementation or mismatched skill ID")
        for node in nodes:
            key = node["id"]
            require(node.get("slot", 0) == casts.get(key, 0) and (key not in casts or node.get("action") == key),
                    f"{key}: wrong Envy action or slot")


def release_version():
    props = (ROOT / "gradle.properties").read_text(encoding="utf-8")
    versions = re.findall(r"(?m)^mod_version[ \t]*=[ \t]*([\w.+-]+)[ \t]*$", props)
    require(len(versions) == 1, "expected one mod_version in gradle.properties")
    return versions[0]


def release_jar(patterns):
    # PowerShell passes '*' literally; other shells may expand it before argparse.
    expected = f"sincrown-{release_version()}.jar"
    matches = [jar for pattern in patterns for jar in pattern.parent.glob(pattern.name)
               if jar.name == expected and jar.is_file()]
    require(len(matches) == 1, f"expected one current release {expected}, found {matches}")
    return matches[0]


def check_jar(jar, resources):
    with zipfile.ZipFile(jar) as archive:
        entries = set(archive.namelist())
        require(len(entries) == len(archive.namelist()) and archive.testzip() is None, "damaged or duplicate ZIP entries")
        meta = "META-INF/neoforge.mods.toml"
        require(meta in entries and b'${' not in archive.read(meta), "unexpanded mod metadata")
        version = re.search(rb'\[\[mods\]\]\s+modId="sincrown"\s+version="([^"]+)"', archive.read(meta))
        require(version and version[1].decode() == release_version(), "wrong JAR mod ID or version")
        for name in ("SlumberMob", "SlumberRealm", "Belphegor", "DreamLink"):
            require(f"com/sincrown/slumber/{name}.class" in entries, f"missing JAR class: {name}")
        for name in ("garden/GardenRealm", "garden/GardenTerraces", "garden/GardenMob", "garden/PorcelainDancer",
                     "garden/Asmodeus", "garden/GardenLink", "garden/AsmodeusRewards", "client/GardenBossFx",
                     "garden/ThornSiren", "lust/LustEcho", "client/GardenPetals", "client/GardenMobFx"):
            require(f"com/sincrown/{name}.class" in entries, f"missing JAR class: {name}")
        extra = {n for n in entries if n.startswith(("assets/", "data/")) and not n.endswith("/")}
        for file in resources.rglob("*"):
            name = file.relative_to(resources).as_posix()
            if file.is_file() and name != meta:
                require(name in entries and archive.read(name) == file.read_bytes(), f"missing or stale JAR resource: {name}")
                extra.discard(name)
        require(not extra, f"unexpected JAR resources: {extra}")
        require({"com/sincrown/SinCrown.class", "com/sincrown/client/SinCrownClient.class"} <= entries,
                "missing entrypoints")
        require(not any(n.endswith(("Tests.class", ".py", ".java", ".log", "BookReview.class"))
                        or n.startswith(("tools/", "com/sincrown/test/")) for n in entries), "non-release content in JAR")
        for name in entries:
            if name.endswith(".class") and not name.startswith("com/sincrown/client/"):
                require(b"net/minecraft/client/" not in archive.read(name), f"client dependency in {name}")


def check_belphegor_motion(assets):
    from unittest.mock import patch
    from art_pipeline import slumber_boss

    # validate() reads its module's ASSETS. Bind it to the tree selected by --assets,
    # including disposable test exports, without regenerating or modifying any rig.
    with patch.object(slumber_boss, "ASSETS", assets):
        stats = slumber_boss.validate()
    lengths = dict(idle=4, press=3, bubbles=3, nap=6, delegate=6, smash=3, exhausted=2.5, roll=2, death=1)
    expected = {f"animation.slumber_lord_belphegor.{action}": int(seconds * 20) + 1
                for action, seconds in lengths.items()}
    expected.update({f"animation.{mob}.idle": 41 for mob in ("waking_core", "proxy_anchor")})
    require({key: values[0] for key, values in stats.items()} == expected, "Belphegor 20 Hz clip coverage")


def check_asmodeus_motion(assets):
    from unittest.mock import patch
    from art_pipeline import asmodeus

    # Re-read the packaged clips, not the animator’s authoring poses. Include the last sample.
    with patch.object(asmodeus, "ASSETS", assets):
        stats = asmodeus.validate()
    ticks = dict(idle=80, decoys=120, censers=120, curtain=30, waltz=60, bow=50, strangle=30, stagger=80, death=20)
    expected = {f"animation.asmodeus.{key}": length + 1 for key, length in ticks.items()}
    expected.update({f"animation.{mob}.idle": 41 for mob in ("puppet_decoy", "scent_censer")})
    require({key: values[0] for key, values in stats.items()} == expected, "Asmodeus 20 Hz clip coverage")


def check_lucifer_motion(assets):
    from unittest.mock import patch
    from art_pipeline import lucifer

    # Re-read the packaged clips, not the animator’s authoring poses. Include the last sample.
    with patch.object(lucifer, "ASSETS", assets):
        stats = lucifer.validate()
    ticks = dict(idle=80, mirrors=120, cores=120, skyfall=30, sweep=60, imbalance=50, judgment=30, stagger=80, death=20)
    expected = {f"animation.lucifer.{key}": length + 1 for key, length in ticks.items()}
    expected.update({f"animation.{mob}.idle": 41 for mob in ("pride_mirror_crown", "sin_pillar_core")})
    require({key: values[0] for key, values in stats.items()} == expected, "Lucifer 20 Hz clip coverage")


def verify(assets=ASSETS, java=ROOT / "src/main/java"):
    errors = []
    resources = assets.parents[1]
    namespace = assets.name
    parsed = {}
    for path in sorted(resources.rglob("*")):
        if path.suffix in (".json", ".mcmeta"):
            try:
                parsed[path] = strict_json(path)
            except (OSError, ValueError) as exc:
                errors.append(f"{path}: {exc}")

    def check(path, action, *args):
        try:
            return action(*args)
        except (ValueError, TypeError, OSError, RuntimeError, KeyError, IndexError, AttributeError, ImportError, EOFError,
                OverflowError, AssertionError) as exc:
            errors.append(f"{path}: {exc}")
            return None

    def sky_mesh(path):
        # SkyMasonry reads four big-endian XYZ triples and RGB per face.
        raw = path.read_bytes()
        require(raw and len(raw) % 27 == 0, f"{path}: truncated sky mesh")
        points = np.ndarray((len(raw)//27, 4, 3), dtype=">i2", buffer=raw, strides=(27,6,2))
        span = np.ptp(points, axis=1)
        require(np.all(np.sort(span, axis=1) == [0,2,2]) and np.all(points[:,:,2] > 0),
                f"{path}: invalid sky block geometry")

    for key in ("blade", "fissure", "treasury"):
        mesh = assets/"sky"/(key+"_sky.mesh")
        check(mesh, sky_mesh, mesh)

    def table(name):
        path = assets / name
        obj = parsed.get(path)
        if not isinstance(obj, dict):
            errors.append(f"{path}: missing or invalid object")
            return {}
        return obj

    def local(ref):
        domain, colon, name = ref.partition(":")
        if not colon:
            return ref
        return name if domain == namespace else None

    def need(path, origin):
        if not path.is_file():
            errors.append(f"{origin}: missing {path}")

    def texture(ref, source):
        name = local(ref)
        if name is None or name.startswith("#"):
            return
        name = name.removeprefix("textures/").removesuffix(".png")
        need(assets / "textures" / f"{name}.png", source)

    en, zh = table("lang/en_us.json"), table("lang/zh_cn.json")
    for key in sorted(en.keys() ^ zh.keys()):
        errors.append(f"{'zh_cn' if key in en else 'en_us'}: missing key {key}")
    for key in en.keys() & zh.keys():
        if any(not isinstance(t, str) or not t.strip() or t == key
               or re.search(r"\b(?:item|block|entity)\.sincrown\.", t) for t in (en[key], zh[key])):
            errors.append(f"empty or untranslated value: {key}")
            continue
        if en[key].count("%s") != zh[key].count("%s"):
            errors.append(f"translation arguments differ: {key}")
    events = table("sounds.json")
    files = set()

    def event_check(event, value):
        require(isinstance(value["sounds"], list) and value["sounds"], "expected nonempty sounds list")
        count = len(value["sounds"])
        if event in sfx_catalog.EVENTS:
            require(count >= 3, f"expected at least three takes: {event}")
        for index, entry in enumerate(value["sounds"], 1):
            item = {"name": entry} if isinstance(entry, str) else entry
            name = local(item["name"])
            require(name and item["name"].startswith(namespace+":") and item.get("type", "file") == "file",
                    f"expected a local Vorbis sample, got {item}")
            require(name == f"{event}_{index}" or (index == 1 and name == event), f"mismatched sample {name}")
            volume = item.get("volume", 1)
            require(type(volume) in (float, int) and 0 < volume <= 1 and type(item.get("stream", False)) is bool,
                    f"invalid volume or stream flag: {item}")
            if event.startswith(("slumber_", "belphegor_", "garden_", "firmament_", "asmodeus_", "lucifer_")) and not event.endswith("_ambient"):
                require(not item.get("stream"), "Slumber one-shots must not stream")
            if event.endswith("_ambient"):
                require(item.get("stream") is True, "ambient loop must use stream: true")
                require(.52 <= volume <= .58, "ambient loop volume outside 0.52–0.58")
            path = assets / "sounds" / f"{name}.ogg"
            require(path not in files, f"duplicate sample: {name}")
            files.add(path)

    durations = {"mirror_ambient": 32, "treasury_ambient": 34, "fissure_ambient": 32,
                 "banquet_ambient": 32, "slumber_ambient": 32, "garden_ambient": 32, "firmament_ambient": 32}

    def sound_check(path):
        # check_ogg applies the builder's decoded seam checks to every *_ambient.ogg.
        frames = check_ogg(path)
        loop_key = path.stem.removesuffix("_2").removesuffix("_3")
        if loop_key in sfx_catalog.EVENTS and loop_key not in durations:
            require(frames.shape[1] == 1, f"expected mono sample: {path.stem}")
        if loop_key in durations:
            require(frames.shape == (durations[loop_key] * RATE, 2), "incorrect ambient duration or channels")

    prefix = f"subtitles.{namespace}."
    for key in en.keys() | zh.keys():
        if key.startswith(prefix) and key.removeprefix(prefix) not in events:
            errors.append(f"orphan sound subtitle {key}")
    for event, spec in events.items():
        subtitle = spec.get("subtitle") if isinstance(spec, dict) else None
        if subtitle != f"subtitles.{namespace}.{event}" or subtitle not in en or subtitle not in zh:
            errors.append(f"sounds.json/{event}: missing or untranslated subtitle {subtitle}")
        check("sounds.json/" + event, event_check, event, spec)
    for sound in sorted(files):
        check(sound, sound_check, sound)
    for sound in set(assets.rglob("*.ogg")) - files:
        errors.append(f"unregistered audio: {sound}")
    def check_png(path):
        with Image.open(path) as image:
            require(image.format == "PNG", "expected PNG")
            image.load()
            require(image.convert("RGBA").getchannel("A").getbbox(), "fully transparent image")
            meta = parsed.get(path.with_suffix(".png.mcmeta"), {}).get("animation")
            if meta is not None:
                w, h = meta.get("width", image.width), meta.get("height", image.width)
                require(w > 0 and h > 0 and image.width % w == 0 and image.height % h == 0
                        and meta.get("frametime", 1) > 0, "invalid animation strip")
                for frame in meta.get("frames", []):
                    index = frame["index"] if isinstance(frame, dict) else frame
                    require(0 <= index < image.width//w * (image.height//h), "frame outside strip")

    for png in assets.rglob("*.png"):
        check(png, check_png, png)
    for meta in assets.rglob("*.png.mcmeta"):
        need(meta.with_suffix(""), meta)
    for anim in assets.rglob("*.animation.json"):
        need(assets/"geo"/anim.name.replace(".animation.json", ".geo.json"), anim)
    for geo in assets.rglob("*.geo.json"):
        name = geo.name.removesuffix(".geo.json")
        tex = assets / "textures/entity" / f"{name}.png"
        mask = tex.with_name(f"{name}_glowmask.png")
        bones = check(geo, check_geo, geo, tex, mask)
        anim = assets / "animations" / f"{name}.animation.json"
        need(anim, geo)
        if bones and anim.is_file():
            check(anim, check_animation, anim, bones)

    def check_model(source, obj):
        seen = set()
        while isinstance(obj, dict):
            materials = obj.get("textures", {})
            for slot, value in materials.items():
                chain = {slot}
                while value.startswith("#"):
                    alias = value[1:]
                    require(alias in materials and alias not in chain, f"missing or cyclic material {value}")
                    chain.add(alias)
                    value = materials[alias]
                texture(value, source)
            for cube in obj.get("elements", []):
                require(vector(cube["from"]) and vector(cube["to"]) and cube["faces"] and
                        all(-16 <= a < b <= 32 for a, b in zip(cube["from"], cube["to"])), "bad cuboid")
                for face in cube["faces"].values():
                    key = face["texture"]
                    if key.startswith("#"):
                        require(key[1:] in obj["textures"], f"missing material {key}")
                    else:
                        texture(key, source)
            parent = obj.get("parent", "")
            if not parent.startswith(namespace + ":"):
                break
            require(parent not in seen, f"cyclic parent {parent}")
            seen.add(parent)
            file = assets / "models" / f"{local(parent)}.json"
            need(file, source)
            obj = parsed.get(file)

    for path, obj in parsed.items():
        if path.is_relative_to(assets / "models"):
            check(path, check_model, path, obj)
        if "blockstates" in path.parts:
            for ref in strings(obj):
                if ref.startswith(namespace + ":"):
                    need(assets / "models" / f"{local(ref)}.json", path)
        if "curios" in path.parts and isinstance(obj, dict) and "icon" in obj:
            texture(obj["icon"], path)
        for ref in strings(obj):
            if ref.endswith(".png") or ref.startswith(f"{namespace}:textures/"):
                texture(ref, path)

    data = resources / "data" / namespace
    code_root = java / "com/sincrown"
    def source(name):
        return (code_root / (name + ".java")).read_text(encoding="utf-8")

    def catalog(folder):
        return {p.relative_to(folder).with_suffix("").as_posix(): obj for p, obj in parsed.items()
                if p.is_relative_to(folder) and p.suffix == ".json"}

    blocks, items, mobs = set(), set(), set()
    slumber_blocks = {"slumber_stone", "slumber_bricks", "slumber_frame", "slumber_pillar", "slumber_crystal",
                      "sleep_cloud", "rising_cloud", "slumber_summon_altar", "slumber_portal"}
    slumber_drops = slumber_blocks - {"slumber_summon_altar", "slumber_portal"}
    slumber_types = {"KEEPER": "clockwork_dreamkeeper", "WEAVER": "veil_dreamweaver", "BUBBLE": "dream_bubble",
                     "BOSS": "slumber_lord_belphegor", "CORE": "waking_core", "PROXY": "proxy_anchor"}
    firmament_drops = {"firmament_marble","cracked_gilded_marble","firmament_portal_frame","firmament_pillar"}
    firmament_blocks = firmament_drops | {"firmament_portal","firmament_summon_altar"}
    firmament_types = {"GUARD":"faceless_praetorian", "CANTOR":"crown_cantor",
                       "BOSS":"lucifer", "MIRROR":"pride_mirror_crown", "CORE":"sin_pillar_core"}
    garden_blocks = {"garden_" + b for b in ("stone", "frame", "bricks", "pillar", "crystal", "summon_altar", "portal")}
    garden_drops = garden_blocks - {"garden_summon_altar", "garden_portal"}
    garden_types = {"DANCER": "porcelain_dancer", "SIREN": "thorn_siren", "PERFUME": "perfume_bolt",
                    "BOSS": "asmodeus", "DECOY": "puppet_decoy", "CENSER": "scent_censer"}
    recipes = catalog(data/"recipe")

    def check_registry():
        registration = "\n".join(source(f) for f in ("TrainingDummy", "registry/ModBlocks", "registry/EnvyItems", "registry/GreedItems",
                                                    "registry/WrathItems", "registry/GluttonyItems", "registry/SlothItems",
                                                    "registry/LustItems", "pride/PrideItems", "garden/GardenRealm", "firmament/FirmamentRealm",
                                                    "rift/MirrorRift", "treasury/SunkenTreasury", "fissure/CinderFissure",
                                                    "banquet/RotBanquet", "slumber/SlumberRealm"))
        blocks.update(re.findall(r'BLOCKS\.register(?:SimpleBlock)?\(\s*"(\w+)"', registration))
        items.update(re.findall(r'ITEMS\.register(?:SimpleItem)?\(\s*"(\w+)"', registration))
        block_items = blocks - {"mirror_portal", "treasury_portal", "cinder_portal", "banquet_portal", "slumber_portal", "garden_portal", "firmament_portal"}
        for name, expected, portal in (("slumber/SlumberRealm", slumber_blocks, "slumber_portal"),
                                       ("firmament/FirmamentRealm", firmament_blocks, "firmament_portal"),
                                       ("garden/GardenRealm", garden_blocks, "garden_portal")):
            realm = source(name)
            fields = dict(re.findall(r'(\w+)\s*=\s*BLOCKS\.register(?:SimpleBlock)?\(\s*"(\w+)"', realm))
            listed = re.search(r'List\.of\(([^)]+)\)\)\s*ITEMS\.registerSimpleBlockItem\(block\)', realm)
            require(set(fields.values()) == expected and listed and
                    {fields[k.strip()] for k in listed[1].split(",")} == expected - {portal},
                    f"{name}: block items must cover all blocks except the portal")
        items.update(block_items)
        types = dict(re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("envy/MirrorMob") + source("treasury/TreasuryMob") + source("fissure/FissureMob") + source("banquet/BanquetMob")))
        types.update(re.findall(r'(\w+)\s*=\s*link\("(\w+)"', source("banquet/BanquetMob")))
        types.update(re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("seed/SinSeedRupture")))
        natives = re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("slumber/SlumberMob"))
        garden = re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("garden/GardenMob"))
        require(len(garden) == len(garden_types) and dict(garden) == garden_types, "Garden entity registry")
        # SlumberMob.BOSS and MirrorMob.BOSS are independent registrations.
        firmament = re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("firmament/FirmamentMob"))
        require(dict(firmament)==firmament_types, "Firmament entity registry")
        dummy = re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("TrainingDummy"))
        entities = [*dummy, *types.items(), *natives, *garden, *firmament]
        mobs.update(mob for _, mob in entities)
        require(len(natives) == len(slumber_types) and dict(natives) == slumber_types,
                f"Slumber entity registry: {set(natives) ^ set(slumber_types.items())}")
        require(len(blocks) == 48 and len(items) == 116 and len(mobs) == len(entities) == 41, "registry coverage changed")
        require(not re.search(r'DeferredSpawnEggItem\(\s*SlumberMob\.(BOSS|CORE|PROXY)\b', registration),
                "unexpected Slumber encounter spawn egg")
        require(slumber_blocks <= blocks and {"slumber_key", "clockwork_seal", "clockwork_dreamkeeper_spawn_egg",
                "veil_dreamweaver_spawn_egg"} <= items and "slumber_portal" not in items, "Slumber blocks or items")
        require({"stasis_bow", "stasis_hammer", "veil_crown", "mark_of_sloth", "sloth_core"} <= items, "missing Sloth items")
        require(set(catalog(assets/"blockstates")) == set(catalog(assets/"models/block")) == blocks,
                "blockstates or block models differ from registered blocks")
        require(set(catalog(assets/"models/item")) == items | {"apocalypse_book", "stasis_bow_pulling_0",
                "stasis_bow_pulling_1", "stasis_bow_pulling_2"},
                "item models differ from registered items, bow pull states and Patchouli cover")
        for block in sorted(blocks):
            require(f"block.sincrown.{block}" in en, f"untranslated block {block}")
            variants = parsed[assets/"blockstates"/(block+".json")]["variants"]
            axes = {"mirror_pillar": "xyz", "mirror_portal": "xz", "treasury_pillar": "xyz", "treasury_portal": "xz",
                    "fissure_pillar": "xyz", "cinder_portal": "xz", "banquet_pillar": "xyz", "banquet_portal": "xz",
                    "firmament_pillar": "xyz", "firmament_portal": "xz", "garden_pillar": "xyz", "garden_portal": "xz",
                    "slumber_pillar": "xyz", "slumber_portal": "xz"}.get(block)
            require(set(variants) == ({f"axis={x}" for x in axes} if axes else {""}) and
                    all(v["model"] == "sincrown:block/"+block for v in variants.values()), f"{block}: invalid variants")
            model = parsed[assets/"models/block"/(block+".json")]
            require(model["elements"] and model["textures"]["particle"].startswith("sincrown:block/") and
                    all(t.startswith("sincrown:block/") for t in model["textures"].values()), f"{block}: invalid model")
        for item in sorted(items | {"apocalypse_book"}):
            obj = parsed[assets/"models/item"/(item+".json")]
            if item in block_items:
                require(obj["parent"] == "sincrown:block/"+item, f"{item}: wrong block item")
                continue
            if item != "apocalypse_book":
                require(f"item.sincrown.{item}" in en, f"untranslated item {item}")
            if item.endswith("_spawn_egg") and item[:-10] not in garden_types.values() and item[:-10] not in firmament_types.values():
                require(obj["parent"] == "minecraft:item/template_spawn_egg" and item[:-10] in mobs,
                        f"{item}: unknown egg or model")
            else:
                require(obj["parent"] in ("minecraft:item/generated", "minecraft:item/handheld")
                        and obj["textures"]["layer0"] == "sincrown:item/"+item, f"{item}: wrong texture or parent")
        client = source("client/SinCrownClient")
        for field, mob in entities:
            require(f"entity.sincrown.{mob}" in en, f"untranslated entity {mob}")
            owner = "TreasuryMob" if mob in ("gilded_taxman", "vault_warden", "gilded_sovereign", "gilded_slash") else "MirrorMob"
            if mob in ("blister_leech", "maw_stalker", "blood_furnace_behemoth", "boiling_vesicle", "flesh_pylon"):
                owner="FissureMob"
            if mob in ("honeycomb_grub", "maw_attendant", "star_eater_beelzebub", "star_morsel", "gastric_gland"): owner="BanquetMob"
            if mob == 'sin_seed_rupture': owner = 'SinSeedRupture'
            if mob == "training_dummy": owner = "com.sincrown.TrainingDummy"
            if mob in slumber_types.values(): owner = "SlumberMob"
            if mob in firmament_types.values(): owner = "FirmamentMob"
            if mob in garden_types.values(): owner = "GardenMob"
            require(f"registerEntityRenderer({owner}.{field}.get()," in client, f"missing renderer {mob}")
            if owner == "GardenMob":
                renderer = "net.minecraft.client.renderer.entity.ThrownItemRenderer" if mob == "perfume_bolt" else "NativeRenderer"
                require(f"registerEntityRenderer({owner}.{field}.get(), {renderer}::new)" in client, f"{mob}: renderer")
                if mob == "perfume_bolt":
                    require("LustItems.PETAL" in source("garden/PerfumeBolt"), "perfume bolt requires a petal")
                    continue
            if owner == "SlumberMob":
                renderer = "DreamBubbleRenderer" if mob == "dream_bubble" else "NativeRenderer"
                require(f"registerEntityRenderer({owner}.{field}.get(), {renderer}::new)" in client,
                        f"{mob}: expected {renderer}")
            if mob == "gilded_slash":
                require("registerEntityRenderer(TreasuryMob.SLASH.get(), GildedSlashRenderer::new)" in client
                        and '"textures/entity/gilded_slash.png"' in source("client/GildedSlashRenderer"),
                        "missing Gilded Reaper wave mesh or texture")
                with Image.open(assets/"textures/entity/gilded_slash.png") as image:
                    require(image.size == (128, 32) and image.mode == "RGBA" and image.getextrema()[3] == (0, 255),
                            "expected a bright cutting edge with transparent trailing falloff")
                continue
            if mob == "dream_bubble":
                require(not (assets/"geo/dream_bubble.geo.json").exists()
                        and '"textures/entity/dream_bubble.png"' in source("client/DreamBubbleRenderer"),
                        "dream bubble must use a sprite, not a rig")
                with Image.open(assets/"textures/entity/dream_bubble.png") as image:
                    require(image.size == (16, 16), "dream bubble sprite size")
                continue
            rig = "shadow_mirror" if mob == "hostile_echo" else mob
            need(assets/"geo"/(rig+".geo.json"), mob)
        require('return "shadow_mirror"' in source("envy/HostileEcho"), "echo rig changed")
        registered = re.findall(r'\bregister\(\s*"([\w.-]+)"', source("registry/ModSounds"))
        sounds = set(registered)
        require(len(registered) == len(sounds), "duplicate sound registration")
        require(sounds == set(events), f"sound registry mismatch: {sounds ^ set(events)}")
        for biome, loop, chance in (("mirror_rift", "mirror_ambient", .009),
                                    ("sunken_treasury", "treasury_ambient", .008),
                                    ("cinder_fissure", "fissure_ambient", .011), ("rot_banquet", "banquet_ambient", .008),
                                    ("slumber_realm", "slumber_ambient", .008), ("inverted_firmament", "firmament_ambient", .008), ("crimson_garden", "garden_ambient", .008)):
            effects = parsed[data/f"worldgen/biome/{biome}.json"]["effects"]
            addition = loop + "_addition"
            require(loop in sounds and addition in sounds and effects["ambient_sound"] == f"sincrown:{loop}"
                    and effects["additions_sound"]["sound"] == f"sincrown:{addition}"
                    and effects["additions_sound"]["tick_chance"] == chance, f"ambient events mismatch: {biome}")

    def check_opening():
        book_id = "apocalypse_book"
        book = parsed[data/"patchouli_books"/book_id/"book.json"]
        require(book["use_resource_pack"], "Patchouli must load client resources")
        need(assets / "models/item" / (local(book["model"]) + ".json"), book_id)
        for label in ("name", "subtitle", "landing_text"):
            require(book[label] in en, f"untranslated book {label}")
        pack = assets / "patchouli_books" / book_id
        recipe_pages = {
            "patchouli:crafting": {"minecraft:crafting_shaped", "minecraft:crafting_shapeless"},
            "patchouli:smithing": {"minecraft:smithing_transform"},
            "patchouli:smelting": {"minecraft:smelting"},
            "patchouli:smoking": {"minecraft:smoking"},
        }
        original = None
        for locale, lang in (("en_us", en), ("zh_cn", zh)):
            root = pack / locale
            categories = catalog(root/"categories")
            entries = catalog(root/"entries")
            used, layout = set(), {}
            require(set(categories) == {"origin", "overload", "rift", "sanctum", "treasury", "fissure", "banquet", "slumber", "garden", "pride"} and "pride" in entries and len(entries) >= 20
                    and {"roadmap", "synergy_guide", "treasury_ritual","sovereign_duel","wrath","fissure_gate","fissure_hunt","wrath_echo","banquet_gate","banquet_hunt",
                         "gluttony","feast_ritual","beelzebub_duel","blood_ritual","behemoth_duel"} <= entries.keys()
                    and {local(e["category"]) for e in entries.values()} == set(categories),
                    f"{locale}: missing chapter, entry or category")
            require({name for name,entry in entries.items() if entry["category"]=="sincrown:banquet"}
                    >= {"gluttony","banquet_gate","banquet_hunt","feast_ritual","beelzebub_duel"},
                    f"{locale}: incomplete Rot Banquet chapter")
            require({"sloth", "slumber_realm", "belphegor"} <=
                    {name for name, entry in entries.items() if entry["category"] == "sincrown:slumber"},
                    f"{locale}: incomplete Slumber chapter")
            require({name for name, entry in entries.items() if entry["category"] == "sincrown:garden"} ==
                    {"lust", "crimson_garden", "asmodeus"}, f"{locale}: incomplete Garden chapter")
            rose_gate, = [page for page in entries["crimson_garden"]["pages"] if page["type"] == "patchouli:multiblock"]
            gate = rose_gate["multiblock"]
            require(rose_gate.get("enable_visualize") is True and gate["mapping"] ==
                    {"0": "sincrown:garden_frame", "F": "sincrown:garden_frame"} and
                    gate["pattern"] == [["_FF_"], ["F  F"], ["F  F"], ["F  F"], ["_0F_"]],
                    f"{locale}: invalid Garden frame projection")
            for entry, fields in (("crimson_garden", ("DANCER", "SIREN")), ("asmodeus", ("BOSS", "DECOY", "CENSER"))):
                previews = {page["entity"] for page in entries[entry]["pages"]
                            if page["type"] == "patchouli:entity" and page.get("scale", 1) > 0}
                require({"sincrown:"+garden_types[k] for k in fields} <= previews, f"{locale}/{entry}: missing preview")
            realm_pages = entries["slumber_realm"]["pages"]
            projection, = [page for page in realm_pages if page["type"] == "patchouli:multiblock"]
            gate = projection["multiblock"]
            require(projection.get("enable_visualize") is True and gate["mapping"] ==
                    {"0": "sincrown:slumber_frame", "F": "sincrown:slumber_frame"} and
                    gate["pattern"] == [["_FF_"], ["F  F"], ["F  F"], ["F  F"], ["_0F_"]],
                    f"{locale}: invalid Slumber frame projection")
            for entry, fields in (("slumber_realm", ("KEEPER", "WEAVER")), ("belphegor", ("BOSS", "CORE", "PROXY"))):
                previews = {page["entity"] for page in entries[entry]["pages"]
                            if page["type"] == "patchouli:entity" and page.get("scale", 1) > 0}
                require({"sincrown:"+slumber_types[k] for k in fields} <= previews,
                        f"{locale}/{entry}: missing entity preview")
            for path, record in catalog(root).items():
                require(record["name"].strip() and (local(record["icon"]) in items or
                        record["icon"] in {"minecraft:amethyst_shard", "minecraft:echo_shard"}),
                        f"{locale}/{path}: unknown icon or empty name")
                layout[path] = {key: value for key, value in record.items()
                                if key not in ("name", "description", "pages")}
            for category in categories.values():
                require(category["description"].strip(), f"{locale}: empty category description")
            for text in [lang[book["landing_text"]], *strings(categories), *strings(entries)]:
                for link in re.findall(r"\$\(l:([^)]+)\)", text):
                    require(local(link) in entries or local(link) in categories, f"{locale}: broken book link {link}")
                for key in re.findall(r"\$\(k:([^)]+)\)", text):
                    require(key in lang, f"unknown book keybind {key}")
                require(not re.search(r"(?:item|block|entity)\.sincrown\.",text), f"untranslated text: {text}")
            for entry, record in entries.items():
                chapter = layout["entries/"+entry]
                pages = record["pages"]
                require(isinstance(pages, list) and pages, f"{locale}/{entry}: empty entry")
                chapter["pages"] = []
                for page in pages:
                    kind = page["type"]
                    require(kind in recipe_pages or kind in {"patchouli:text", "patchouli:multiblock",
                            "patchouli:spotlight", "patchouli:entity"}, f"unknown page {kind}")
                    if kind in recipe_pages:
                        require("recipe" in page, f"{entry}: missing recipe")
                    else:
                        require(page["text"].strip(), f"{locale}/{entry}: empty page")
                    if kind == "patchouli:spotlight":
                        require(local(page["item"]) in items, f"{entry}: missing spotlight item")
                    if kind == "patchouli:entity":
                        require(local(page["entity"]) in mobs, f"{entry}: missing display entity")
                    if kind == "patchouli:multiblock":
                        multi = page["multiblock"]
                        require(all(local(b) in blocks for b in multi["mapping"].values()) and
                                all(set(row) <= set(multi["mapping"]) | {"_", " "}
                                    for layer in multi["pattern"] for row in layer), "invalid projection")
                    for tag in ("recipe", "recipe2"):
                        if tag in page:
                            key = local(page[tag])
                            require(key in recipes and recipes[key]["type"] in recipe_pages.get(kind, ()),
                                    f"{entry}: wrong or missing recipe {page[tag]}")
                            used.add(key)
                    layout_page = {k:v for k,v in page.items() if k not in ("name", "title", "text")}
                    layout_page["references"] = sorted(re.findall(r"\$\(([lk]:[^)]+)\)", page.get("text","")))
                    chapter["pages"].append(layout_page)
            require(used == set(recipes) - {"legacy_hammer_to_bow"}, f"{locale}: missing recipes {set(recipes) - used - {'legacy_hammer_to_bow'}}")
            require(original is None or original == layout, f"{locale}: book layouts or IDs differ")
            original = layout
    def check_skills():
        require(set(catalog(data/"skill_trees")) == {"gluttony", "sloth", "greed", "lust", "envy", "wrath", "pride"},
                "missing or unexpected skill path")
        actions = set(re.findall(r'"(\w+)"', source("skill/SkillActions")))
        require(actions == {n["action"] for tree in catalog(data/"skill_trees").values()
                            for n in tree["nodes"] if n.get("slot")}, "registered actions differ from skill trees")
        for path in (data/"skill_trees").glob("*.json"):
            check(path, check_tree, path, parsed[path], actions)
            seal = assets/"textures/gui/seal"/f"{path.stem}.png"
            with Image.open(seal) as image:
                require(image.size == (32, 32), f"bad seal {path.stem}")
            for section in ("lore", "engine", "backlash"):
                require(f"altar.sincrown.{path.stem}.{section}" in en, f"missing {path.stem} {section}")
            for node in parsed[path]["nodes"]:
                key = f"skill.sincrown.{node['id']}"
                require(key in en and key+".description" in en, f"missing tooltip {key}")
        for path in (assets/"textures/block").glob("*.png"):
            with Image.open(path) as image:
                require(image.size == (16, 16) or path.with_suffix(".png.mcmeta").exists(), f"bad tile {path}")

    def check_modpack_tags():
        for name in ("entity_type/bosses", "entity_type/elites", "entity_type/resonance_immune",
                     "item/greed/blacklist", "damage_type/weapon_hits"):
            require(isinstance(parsed[data/"tags"/(name+".json")]["values"], list), name)
        for tag in (data/"tags/item/greed").glob("value_*.json"):
            for value in parsed[tag]["values"]:
                if isinstance(value, str):
                    require(value.startswith(("sincrown:", "minecraft:")), f"mandatory external item in {tag}")
                else:
                    require(value["required"] is False, f"mandatory external reference {value} in {tag}")

    def check_advancements():
        milestones = catalog(data/"advancement")
        branches = {
            "two_crowns": ("root","greed_core","impossible"),
            "three_crowns": ("two_crowns","wrath_core","impossible"),
            "tri_sin_resonance": ("root","mark_of_envy","impossible"),
            "awaken_greed": ("root","greed_coin","impossible"),
            "enter_treasury": ("awaken_greed","treasury_key","changed_dimension"),
            "three_seals": ("enter_treasury","vault_seal","inventory_changed"),
            "gilded_reaper": ("awaken_greed","gilded_reaper","recipe_crafted"),
            "gilded_monocle": ("awaken_greed","gilded_monocle","recipe_crafted"),
            "gilded_sovereign": ("three_seals","greed_core","impossible"),
            "awaken_sloth": ("root", "mark_of_sloth", "impossible"),
            "enter_slumber": ("awaken_sloth", "slumber_key", "changed_dimension"),
            "three_clockwork_seals": ("enter_slumber", "clockwork_seal", "inventory_changed"),
            "stasis_bow": ("awaken_sloth", "stasis_bow", "recipe_crafted"),
            "veil_crown": ("awaken_sloth", "veil_crown", "recipe_crafted"),
            "defeat_belphegor": ("three_clockwork_seals", "sloth_core", "impossible"),
            "eternal_slumber": ("defeat_belphegor", "sloth_core", "impossible"),
            "awaken_lust": ("root", "mark_of_lust", "impossible"),
            "enter_garden": ("awaken_lust", "garden_key", "changed_dimension"),
            "three_vow_seals": ("enter_garden", "vow_seal", "inventory_changed"),
            "thorn_whipblade": ("awaken_lust", "thorn_whipblade", "recipe_crafted"),
            "crimson_veil": ("awaken_lust", "crimson_veil", "recipe_crafted"),
            "defeat_lucifer": ("three_crowns", "pride_core", "impossible"),
            "defeat_asmodeus": ("three_vow_seals", "lust_core", "impossible"),
            "crimson_theater": ("defeat_asmodeus", "mark_of_lust", "impossible"),
            "charge_whip": ("defeat_asmodeus", "thorn_whipblade", "recipe_crafted"),
            "awaken_gluttony": ("root","amber_marrow","impossible"),
            "maw_cleaver": ("awaken_gluttony","maw_cleaver","recipe_crafted"),
            "bottomless_maw": ("awaken_gluttony","bottomless_maw","recipe_crafted"),
            "awaken_wrath": ("root","blood_cinder","impossible"),
            "enter_banquet": ("awaken_gluttony","banquet_key","changed_dimension"),
            "star_eater_beelzebub": ("three_feast_seals","gluttony_core","impossible"),
            "three_feast_seals": ("enter_banquet","feast_seal","inventory_changed"),
            "enter_fissure": ("awaken_wrath","fissure_key","changed_dimension"),
            "three_blood_seals": ("enter_fissure","blood_seal","inventory_changed"),
            "cinder_greataxe": ("awaken_wrath","cinder_greataxe","recipe_crafted"),
            "cinder_vambrace": ("awaken_wrath","cinder_vambrace","recipe_crafted"),
            "blood_furnace_behemoth": ("three_blood_seals","wrath_core","impossible"),
        }
        required = {"root", "awaken", "enter_rift", "three_cores", "shardblade", "mask", "faceless_mimic"} | set(branches)
        require(set(milestones) == required, f"missing or unknown milestone: {set(milestones) ^ required}")
        for key, record in milestones.items():
            current, seen = key, set()
            while current != "root":
                require(current in milestones and current not in seen, f"broken parent chain: {key}")
                seen.add(current)
                current = local(milestones[current]["parent"])
            ui = record["display"]
            require(local(ui["icon"]["id"]) in items, f"{key}: invalid advancement icon")
            for field in ("title", "description"):
                require(ui[field]["translate"] in en, f"{key}: missing {field} translation")
            criteria = record["criteria"]
            if key in branches:
                parent, icon, trigger = branches[key]
                require(record["parent"]=="sincrown:"+parent and ui["icon"]["id"]=="sincrown:"+icon
                        and set(criteria)=={"achieved"} and criteria["achieved"]["trigger"]=="minecraft:"+trigger,
                        key+": incorrect parent, icon or trigger")
                for field in ("title", "description"):
                    text = f"advancement.sincrown.{key}.{field}"
                    require(ui[field]["translate"]==text and text in en and text in zh, key+": missing bilingual text")
            require(criteria and ("requirements" not in record or
                    {v for group in record["requirements"] for v in group} == set(criteria)), f"{key}: invalid criteria")
            for name, criterion in criteria.items():
                trigger = criterion["trigger"]
                if trigger == "minecraft:recipe_crafted":
                    recipe_id = criterion["conditions"]["recipe_id"]
                    if key in ("stasis_bow", "veil_crown", "thorn_whipblade", "crimson_veil", "charge_whip"):
                        require(recipe_id == "sincrown:"+key, f"{key}: expected matching recipe")
                    recipe = recipes[local(recipe_id)]
                    require(recipe["result"]["id"] == ui["icon"]["id"], f"{key}: mismatched craft target")
                elif trigger == "minecraft:changed_dimension":
                    target = {"enter_rift":"mirror_rift", "enter_treasury":"sunken_treasury","enter_fissure":"cinder_fissure","enter_banquet":"rot_banquet",
                              "enter_slumber": "slumber_realm", "enter_garden": "crimson_garden"}[key]
                    require(criterion["conditions"]["to"] == "sincrown:"+target, "wrong destination")
                elif trigger == "minecraft:inventory_changed":
                    item, = criterion["conditions"]["items"]
                    require((key == "three_seals" and item["items"] == "sincrown:vault_seal" and item["count"] == {"min":3})
                             or (key == "three_feast_seals" and item["items"] == "sincrown:feast_seal" and item["count"] == {"min":3})
                             or (key == "three_blood_seals" and item["items"] == "sincrown:blood_seal" and item["count"] == {"min":3})
                             or (key == "three_vow_seals" and item["items"] == "sincrown:vow_seal" and item["count"] == {"min":3})
                             or (key == "three_clockwork_seals" and item["items"] == "sincrown:clockwork_seal" and item["count"] == {"min":3})
                             or (key == "three_cores" and item["items"] == "sincrown:shattered_mirror_core"
                             and item["count"] == {"min":3}) or (key == "root" and item["items"] == "patchouli:guide_book"
                             and item["components"] == {"patchouli:book":"sincrown:apocalypse_book"}), f"{key}: wrong item")
                else:
                    require(trigger == "minecraft:impossible" and name == "achieved"
                            and f'award(player, "{key}")' in source("registry/Milestones"), f"{key}: unhandled milestone")
        require("parent" not in milestones["root"] and "background" in milestones["root"]["display"],
                "invalid advancement root")

    def check_belphegor_rewards():
        realm = source("slumber/SlumberRealm")
        require("slumber.sincrown.dormant" not in realm and "SlumberMob.BOSS.get().create(" in realm and
                "instanceof ServerPlayer" in realm and "SEAL.get()" in realm and
                re.search(r'\.addFreshEntity\([^)]+\).*?\.shrink\(3\)', realm, re.S) and
                realm.count(".shrink(") == 1,
                "expected server-side Belphegor summon before consuming three seals")
        boss = source("slumber/Belphegor")
        require(re.search(r'SinEngine\.completeDimension\(\w+,\s*(?:SinType\.)?SLOTH,', boss) and
                ".reserveSloth(" in boss and ".claimSloth(" in boss and ".defeatSloth()" in boss and
                re.search(r'SlothItems\.MARK,\s*SlothItems\.CORE', boss) and
                re.search(r'grantCapstone\(PathProgress\.ETERNAL_SLUMBER,\s*4\)', boss),
                "missing Belphegor victory, personal loot or Eternal Slumber gift")
        world = source("data/SinWorldData")
        require('put("sloth_rewards",' in world and 'getCompound("sloth_rewards")' in world and
                "Belphegor.claim(player)" in source("SinCrown"), "missing deferred Sloth rewards or claim hook")

    def check_survival():
        sloth_rewards = {"sincrown:sloth_core", "sincrown:mark_of_sloth"}
        lust_rewards = {"sincrown:lust_core", "sincrown:mark_of_lust"}
        personal_rewards = sloth_rewards | lust_rewards
        drops = blocks - {"mirror_portal", "mirror_summon_altar", "treasury_portal", "treasury_summon_altar", "cinder_portal", "blood_summon_altar", "banquet_portal", "feast_summon_altar",
                          "slumber_portal", "slumber_summon_altar", "garden_portal", "firmament_portal", "garden_summon_altar", "firmament_summon_altar"}
        pickaxe = parsed[resources/"data/minecraft/tags/block/mineable/pickaxe.json"]["values"]
        for block in sorted(drops):
            loot = parsed[data/"loot_table/blocks"/(block+".json")]
            # Both clouds are hand-breakable; stone blocks still require a pickaxe.
            require((block in {"sleep_cloud", "rising_cloud"} or "sincrown:"+block in pickaxe)
                    and "sincrown:"+block in strings(loot), f"{block}: no recovery")
            if block in slumber_drops or block in garden_drops:
                pool, = loot["pools"]
                require(loot["type"] == "minecraft:block" and not loot.get("functions") and not pool.get("functions")
                        and pool["rolls"] == 1 and not pool.get("bonus_rolls") and pool.get("conditions", []) in
                        ([], [{"condition": "minecraft:survives_explosion"}]) and
                        pool["entries"] == [{"type": "minecraft:item", "name": "sincrown:"+block}], f"{block}: must drop itself")
        for block in (slumber_blocks - slumber_drops) | (garden_blocks - garden_drops):
            require(not (data/f"loot_table/blocks/{block}.json").exists(), f"{block}: unexpected loot table")
        for name, table in catalog(data/"loot_table").items():
            for key in strings(table):
                if key.startswith("sincrown:"):
                    require(local(key) in items, f"{name}: unregistered loot {key}")
                    require(key not in personal_rewards, f"{name}: personal boss reward in ordinary loot: {key}")
                    if key == "sincrown:clockwork_seal":
                        require(name == "chests/stopped_clocktower", f"{name}: unexpected clockwork seal source")
                    if key == "sincrown:vow_seal":
                        require(name == "chests/rose_pavilion", f"{name}: unexpected seal source")
        shards = parsed[data/"tags/item/mirror_shards.json"]["values"]
        require(set(shards) == {"sincrown:hollow_mirror_shard", "sincrown:rift_shard"}, "missing shard alternative")
        require(recipes["apocalypse_book"]["result"]["components"]["patchouli:book"] == "sincrown:apocalypse_book",
                "guide binding missing")
        require(recipes["charge_shardblade"]["result"]["components"]["sincrown:mirror_energy"] == 100,
                "broken blade recharge")
        materials = {"stick", "bone", "honey_block", "honeycomb", "leather", "book", "charcoal", "cobbled_deepslate", "gold_ingot", "amethyst_shard",
                     "iron_ingot", "iron_axe", "iron_sword", "diamond_sword", "obsidian", "diamond", "gold_block",
                     "magma_block", "blaze_rod", "iron_block", "deepslate_bricks", "magma_cream",
                     "packed_ice", "clock", "phantom_membrane", "string", "chain", "rose_bush", "ender_pearl", "ender_eye", "amethyst_block"}
        materials.update(("coal", "target", "oak_log", "oak_planks"))
        vanilla_examples = {"minecraft:logs": ["minecraft:oak_log"], "minecraft:planks": ["minecraft:oak_planks"]}
        accessible = {"minecraft:"+item for item in materials}
        salvage_outputs = {"minecraft:" + item for item in (
            "gold_nugget", "gold_ingot", "paper", "glowstone_dust", "amethyst_shard", "magma_cream",
            "iron_ingot", "fire_charge", "honeycomb", "honey_block", "bone_meal", "string", "red_dye",
            "quartz", "packed_ice")}
        inputs = {}
        for name, spec in recipes.items():
            if spec["type"] == "minecraft:crafting_shaped":
                pattern = spec["pattern"]
                require(1 <= len(pattern) <= 3 and 1 <= len(pattern[0]) <= 3
                        and all(len(row) == len(pattern[0]) for row in pattern)
                        and set("".join(pattern))-{" "} == set(spec["key"]), f"{name}: invalid crafting layout")
                parts = spec["key"].values()
            elif spec["type"] == "minecraft:crafting_shapeless":
                parts = spec["ingredients"]
                require(1 <= len(parts) <= 9, f"{name}: invalid ingredient count")
            elif spec["type"] in ("minecraft:smelting", "minecraft:smoking"):
                parts = [spec["ingredient"]]
                require(type(spec["cookingtime"]) is int and spec["cookingtime"] > 0 and
                        type(spec["experience"]) in (float, int) and spec["experience"] >= 0,
                        f"{name}: invalid cooking time or experience")
            else:
                require(spec["type"] == "minecraft:smithing_transform", f"{name}: unknown crafting station")
                parts = [spec[key] for key in ("template", "base", "addition")]
            inputs[name] = [[p["item"]] if "item" in p else
                            vanilla_examples[p["tag"]] if p["tag"] in vanilla_examples else
                            parsed[data/"tags/item"/(local(p["tag"])+".json")]["values"] for p in parts]
            result = spec["result"]["id"]
            require(local(result) in items or result == "patchouli:guide_book" or
                    (name.startswith("reclaim_") and result in salvage_outputs), f"{name}: bad craft output")
            require(result not in personal_rewards, f"{name}: personal boss reward is craftable")
            require(result != "sincrown:clockwork_seal", f"{name}: clockwork seal must come from the tower")

        for station, ticks in (("smelting", 200), ("smoking", 100)):
            key = "reclaim_honeycomb_from_" + station
            spec = recipes[key]
            require(spec["type"] == "minecraft:" + station and spec["cookingtime"] == ticks and
                    spec["ingredient"] == {"tag": "sincrown:honeycomb_sources"} and
                    set(inputs[key][0]) == {"sincrown:honey_chitin", "sincrown:gilded_marrow_ingot"} and
                    spec["result"]["id"] == "minecraft:honeycomb" and spec["result"].get("count", 1) == 1,
                    f"{key}: expected one honeycomb from either common Banquet drop")
        # A 2x2 square is already the vanilla honeycomb block recipe.
        honey = recipes["reclaim_honey_block_from_honeycomb"]
        require(honey["type"] == "minecraft:crafting_shaped" and honey["pattern"] == [" H ", "H H", " H "]
                and honey["key"] == {"H": {"item": "minecraft:honeycomb"}}
                and honey["result"]["id"] == "minecraft:honey_block" and honey["result"].get("count", 1) == 1,
                "four honeycombs in a diamond must make one honey block")

        # Legacy-save conversion is deliberately not reachable from fresh survival ingredients.
        inputs.pop("legacy_hammer_to_bow", None)
        for name, count in (("slumber_key", 1), ("slumber_frame", 4)):
            require(recipes[name]["result"].get("count", 1) == count, f"{name}: incorrect output count")
        for name in ("stasis_bow", "veil_crown", "slumber_key", "slumber_frame", "garden_frame", "garden_key"):
            require(recipes[name]["type"].startswith("minecraft:crafting_")
                    and recipes[name]["result"]["id"] == "sincrown:" + name
                    and inputs[name] and all(group and set(group) <= accessible for group in inputs[name]),
                    f"{name}: must be craftable from vanilla materials alone")

        def reachable():
            pending = set(inputs)
            while True:
                ready = {key for key in pending if all(accessible.intersection(group) for group in inputs[key])}
                if not ready:
                    return pending
                pending -= ready
                accessible.update(recipes[key]["result"]["id"] for key in ready)

        # Neither the altar nor the gate can rely on anything behind the gate.
        reachable()
        require({"sincrown:sin_altar", "sincrown:ritual_pedestal", "patchouli:guide_book",
                 "sincrown:mirror_stone", "sincrown:mirror_rift_key",
                 "sincrown:gilded_blackstone_frame", "sincrown:treasury_key",
                 "sincrown:cinder_frame", "sincrown:fissure_key", "sincrown:banquet_frame", "sincrown:banquet_key",
                 "sincrown:slumber_frame", "sincrown:slumber_key", "sincrown:garden_frame", "sincrown:garden_key"} <= accessible, "circular opening progression")
        # Awakening pays coins before the player enters any dimension.
        accessible.add("sincrown:greed_coin")
        accessible.add("sincrown:blood_cinder")
        blocked = reachable()
        require(not blocked.intersection({"cinder_greataxe","cinder_vambrace","wrath_core","charge_greataxe"})
                and {"sincrown:cinder_greataxe","sincrown:cinder_vambrace","sincrown:wrath_core"} <= accessible,
                "Wrath recipes must be reachable before any boss")
        charge = recipes["charge_greataxe"]
        require(charge["type"] == "minecraft:smithing_transform" and
                charge["result"]["components"]["sincrown:wrath_energy"] == 100 and
                charge["base"]["item"] == charge["result"]["id"] == "sincrown:cinder_greataxe" and
                charge["template"]["item"] == "sincrown:wrath_core" and
                charge["addition"]["item"] == "sincrown:blood_cinder", "invalid greataxe recharge")
        require({"sincrown:gilded_reaper", "sincrown:gilded_monocle"} <= accessible,
                "Greed crafting requires a boss or a circular ingredient")
        charge = recipes["charge_reaper"]
        require(charge["result"]["components"]["sincrown:greed_energy"] == 100
                and charge["base"]["item"] == charge["result"]["id"] == "sincrown:gilded_reaper"
                and charge["template"]["item"] == "sincrown:greed_core", "invalid reaper recharge")
        for name in ("gilded_blackstone_frame", "treasury_key"):
            require(all(group and all(item.startswith("minecraft:") for item in group) for group in inputs[name]),
                    "gate must use only overworld materials: "+name)
        accessible.update(("sincrown:amber_honey_cluster","sincrown:banquet_bricks","sincrown:banquet_pillar"))
        accessible.update(("sincrown:blood_crystal_cluster","sincrown:fissure_bricks","sincrown:fissure_pillar"))
        accessible.add("sincrown:gilded_crystal_cluster")
        accessible.update("sincrown:"+block for block in slumber_drops | garden_drops | firmament_drops)
        for table in ("entities/hollow_stalker", "entities/mirror_sentinel", "chests/mirror_watchtower",
                      "entities/gilded_taxman", "entities/vault_warden", "chests/sealed_vault_tower",
                      "entities/honeycomb_grub", "entities/maw_attendant", "chests/banquet_cellar",
                      "entities/blister_leech", "entities/maw_stalker", "chests/slag_bastion",
                      "entities/faceless_praetorian", "entities/crown_cantor", "chests/broken_crown_tower",
                      "entities/porcelain_dancer", "entities/thorn_siren", "chests/rose_pavilion",
                      "entities/clockwork_dreamkeeper", "entities/veil_dreamweaver", "chests/stopped_clocktower"):
            accessible.update(s for s in strings(parsed[data/"loot_table"/(table+".json")]) if s.startswith("sincrown:"))
        pending = reachable()
        require(pending == {"charge_shardblade", "charge_reaper", "charge_whip", "ascend_blade"},
                f"unreachable pre-boss recipes: {pending}")
        accessible.update(("sincrown:greed_core", "sincrown:mark_of_greed"))
        accessible.update(("sincrown:envy_core", "sincrown:mark_of_envy", "sincrown:rift_shard",
                           "sincrown:fractured_emerald_crystal"))
        altars = {"mirror_summon_altar", "treasury_summon_altar", "blood_summon_altar", "feast_summon_altar",
                  "slumber_summon_altar", "garden_summon_altar", "firmament_summon_altar"}
        required = {"sincrown:"+i for i in items - altars if not i.endswith("_spawn_egg") and i != "stasis_hammer"}
        require("WrathItems.MARK, WrathItems.CORE" in source("fissure/BloodFurnaceBehemoth")
                and "sincrown:blood_seal" in accessible, "missing Moloch offering or personal loot")
        accessible.update(("sincrown:mark_of_wrath","sincrown:wrath_core"))
        require("GluttonyItems.MARK.get()" in source("command/SinCommands"), "missing debug mark reward")
        require("GluttonyItems.MARK, GluttonyItems.CORE" in source("banquet/StarEaterBeelzebub")
                and "sincrown:feast_seal" in accessible, "missing Beelzebub offering or personal loot")
        accessible.add("sincrown:mark_of_gluttony")
        require("sincrown:clockwork_seal" in accessible and personal_rewards.isdisjoint(accessible)
                and "sincrown:slumber_crystal" in accessible and reachable() == {"charge_whip", "ascend_blade"},
                "Hammer recharge must be available before the belfry victory; personal loot must not")
        check_belphegor_rewards()
        accessible.update(sloth_rewards)
        require(reachable() == {"charge_whip", "ascend_blade"} and "sincrown:vow_seal" in accessible and lust_rewards.isdisjoint(accessible),
                "Lust recharge must require the theater victory")
        realm, boss, rewards = map(source, ("garden/GardenRealm", "garden/Asmodeus", "garden/AsmodeusRewards"))
        require("GardenMob.BOSS.get().create(" in realm and "garden.sincrown.pending" not in realm and
                "stack.getCount() >= 3" in realm and "stack.is(SEAL.get())" in realm and
                "if (!level.addFreshEntity(boss)) return false;" in realm and realm.count(".shrink(") == 1 and
                realm.index(".addFreshEntity(boss)") < realm.index("seals.shrink(3)"), "Garden offering transaction")
        require("AsmodeusRewards.complete(" in boss and "SinEngine.completeDimension(server, LUST, winners)" in rewards
                and ".reserveLust(" in rewards and ".claimLust(" in rewards and ".defeatLust()" in rewards
                and "LustItems.MARK, LustItems.CORE" in rewards and "grantCapstone(PathProgress.THEATER, 4)" in rewards,
                "Asmodeus: missing personal loot or permanent capstone")
        world = source("data/SinWorldData")
        require('put("lust_rewards",' in world and 'getCompound("lust_rewards")' in world and
                "AsmodeusRewards.claim(player)" in source("SinCrown"), "missing Lust rewards or claim hook")
        accessible.update(lust_rewards)
        require(reachable()=={"ascend_blade"} and "PrideItems.MARK, PrideItems.CORE" in source("firmament/LuciferRewards")
                and "FirmamentRealm.FLAKE.get()" in source("firmament/Lucifer"), "Lucifer personal rewards and crown flakes")
        accessible.update(("sincrown:pride_core", "sincrown:mark_of_pride", "sincrown:crown_gold_flake"))
        pending = reachable()
        require(not pending and required <= accessible, f"survival gaps: {pending}, {required - accessible}")
        commands = source("command/SinCommands")
        require("case LUST -> java.util.List.of(LustItems.CORE.get(), LustItems.MARK.get())" in commands and
                "case LUST -> data.defeatLust()" in commands, "missing /sincrown boss clear lust [sanctum]")
        require('literal("boss").then(victory)' in commands and 'victory = literal("clear")' in commands
                and re.search(r'List\.of\([^)]*SinType\.SLOTH\b[^)]*\)\)\s*\{\s*victory\.then', commands)
                and 'literal("sanctum")' in commands
                and "case SLOTH -> java.util.List.of(SlothItems.CORE.get(), SlothItems.MARK.get())" in commands,
                "missing /sincrown boss clear sloth [sanctum] debug rewards")

    def check_pride():
        nodes = parsed[data/"skill_trees/pride.json"]["nodes"]
        require([n["required_realms"] for n in nodes] == [i//3*2 for i in range(12)], "Pride gates")
        require([n["cooldown"] for n in nodes if n.get("slot")] == [120,140,200,1200], "Pride timers")
        for key in ("broken_crown_blade", "unclaimed_crown"):
            require(key in recipes and key in items, key)
            with Image.open(assets/"textures/item"/(key+".png")) as image:
                require(image.size == (32,32),key)
        for n in nodes:
            with Image.open(assets/"textures/skill"/(n["id"]+".png")) as image:
                require(image.size == (16,16),n["id"])
        require(sum(k.startswith("pride_") for k in events) == 8, "Pride sounds")

    def check_lust():
        nodes = parsed[data/"skill_trees/lust.json"]["nodes"]
        keys = ("lust_awakening crimson_bond thorn_kiss shared_agony devoted_finale silk_step scent_snare "
                "unbroken_thread thorn_vow velvet_leech scapegoat_oath crimson_theater").split()
        require([n["id"] for n in nodes] == keys, "Lust roster")
        require({n["slot"]: (n["action"], n["cooldown"]) for n in nodes if n.get("slot")} ==
                {1: ("thorn_kiss", 120), 2: ("silk_step", 140), 3: ("thorn_vow", 180),
                 4: ("crimson_theater", 1200)}, "Lust actions and cooldowns")
        for node, ref in zip(nodes, parsed[data/"skill_trees/sloth.json"]["nodes"], strict=True):
            key = node["id"]
            require(all(node.get(k) == ref.get(k) for k in ("x", "y", "rank", "karma", "slot")), key+": layout")
            for part in ("live", "full"):
                require(f"detail.sincrown.{part}.{key}" in en, key+": missing "+part)
            with Image.open(assets/"textures/skill"/(key+".png")) as image:
                require(image.size == (16, 16) and image.getbbox(), key+": icon")
        gear = {"thorn_whipblade", "crimson_veil", "mark_of_lust", "lust_core", "thorn_petal"}
        require(gear <= items, "missing Lust gear")
        for key in gear:
            side = 16 if key == "thorn_petal" else 32
            with Image.open(assets/"textures/item"/(key+".png")) as image:
                require(image.size == (side, side) and image.getbbox(), key+": item")
        for slot, key in (("sin_relic", "crimson_veil"), ("sin_mark", "mark_of_lust")):
            require("sincrown:"+key in parsed[data.parent/"curios/tags/item"/(slot+".json")]["values"], key)
        for key, size in {"title": (110, 16), "plate": (116, 30), "learned": (34, 34), "mark": (32, 32),
                          "petal": (16, 16), "wing": (32, 16)}.items():
            with Image.open(assets/"textures/gui"/f"lust_{key}.png") as image:
                require(image.size == size and image.getbbox(), "Lust HUD: "+key)
        for key in ("lust_transfer", "lust_pierce", "lust_strike", "lust_sting"):
            require(parsed[data/"damage_type"/(key+".json")]["scaling"] == "never", key)
            for tag in ("bypasses_armor", "bypasses_cooldown"):
                values = parsed[data.parent/"minecraft/tags/damage_type"/(tag+".json")]["values"]
                require(("sincrown:"+key in values) == (key != "lust_strike" or tag == "bypasses_cooldown"), key+tag)
        charge = recipes["charge_whip"]
        require(charge["type"] == "minecraft:smithing_transform"
                and charge["base"]["item"] == charge["result"]["id"] == "sincrown:thorn_whipblade"
                and charge["template"]["item"] == "sincrown:lust_core"
                and charge["addition"]["item"] == "sincrown:thorn_petal"
                and charge["result"]["components"]["sincrown:lust_energy"] == 100, "invalid whip recharge")
        require(sum(k.startswith("lust_") for k in events) == 11, "Lust sounds")

    def check_sloth():
        nodes = parsed[data/"skill_trees/sloth.json"]["nodes"]
        reference = parsed[data/"skill_trees/gluttony.json"]["nodes"]
        keys = ("sloth_awakening inert_poise heavy_slump crushing_inertia lingering_weight sloth_blink "
                "cloud_drift dream_anchor stasis_veil deferred_pain shared_stillness eternal_slumber").split()
        require([n["id"] for n in nodes] == keys, "Sloth roster")
        require({n["slot"]: (n["action"], n["cooldown"]) for n in nodes if n.get("slot")} ==
                {1: ("heavy_slump", 80), 2: ("sloth_blink", 120), 3: ("stasis_veil", 160),
                 4: ("eternal_slumber", 1200)}, "Sloth action, slot or cooldown")
        for node, ref in zip(nodes, reference, strict=True):
            key = node["id"]
            require(all(node.get(k) == ref.get(k) for k in ("x", "y", "rank", "karma", "slot")), key+": layout")
            with Image.open(assets/"textures/skill"/(key+".png")) as image:
                require(image.size == (16, 16) and image.getbbox(), key+": icon")
        for name in ("stasis_bow", "stasis_hammer", "veil_crown", "mark_of_sloth", "sloth_core"):
            size = 16 if name == "sloth_core" else 32
            with Image.open(assets/"textures/item"/(name+".png")) as image:
                require(image.size == (size, size) and image.getbbox(), name+": item")
        for i in range(3):
            with Image.open(assets/"textures/item"/f"stasis_bow_pulling_{i}.png") as image:
                require(image.size == (32, 32) and image.getbbox(), f"bow pull {i}")
            require(parsed[assets/"models/item"/f"stasis_bow_pulling_{i}.json"]["parent"] == "minecraft:item/generated",
                    f"bow pull model {i}")
        require(parsed[assets/"models/item/stasis_hammer.json"]["parent"] == "minecraft:item/handheld", "hammer pose")
        with Image.open(assets/"textures/entity/stasis_arrow.png") as image:
            require(image.size == (32, 32) and image.getbbox(), "stasis arrow texture")
        for slot, item in (("sin_relic", "veil_crown"), ("sin_mark", "mark_of_sloth")):
            require("sincrown:"+item in parsed[data.parent/"curios/tags/item"/(slot+".json")]["values"], item)
        for name, size in {"title": (110, 16), "plate": (116, 32), "flow": (98, 4), "prime": (98, 4),
                           "learned": (34, 34), "focus": (48, 48)}.items():
            with Image.open(assets/"textures/gui"/f"sloth_{name}.png") as image:
                require(image.size == size and image.getbbox(), "Sloth HUD: "+name)
        for key in ("sloth_pressure", "sloth_pierce", "sloth_arrow"):
            require(parsed[data/"damage_type"/(key+".json")]["scaling"] == "never", key)
            for tag in ("bypasses_armor", "bypasses_cooldown"):
                values = parsed[data.parent/"minecraft/tags/damage_type"/(tag+".json")]["values"]
                require(("sincrown:"+key in values) == (key == "sloth_pierce" or tag == "bypasses_cooldown"),
                        f"{tag}: {key}")
        require(sum(k.startswith("sloth_") for k in events) == 16, "Sloth sounds")
        for key in keys:
            for part in ("full", "live"):
                require(f"detail.sincrown.{part}.{key}" in en, f"{key}: missing {part} tooltip")
        for item in ("stasis_bow", "stasis_hammer", "veil_crown", "mark_of_sloth"):
            require(f"item.sincrown.{item}.hint" in en, "missing hint: "+item)

    def check_gluttony():
        nodes = parsed[data/"skill_trees/gluttony.json"]["nodes"]
        reference = parsed[data/"skill_trees/wrath.json"]["nodes"]
        for n, ref in zip(nodes, reference, strict=True):
            require(all(n.get(k)==ref.get(k) for k in ("x","y","rank","karma","slot")), n["id"]+": layout")
            with Image.open(assets/"textures/skill"/(n["id"]+".png")) as image:
                require(image.size==(16,16) and image.getbbox(), n["id"]+": icon")
            for part in ("full", "live"):
                require("detail.sincrown."+part+"."+n["id"] in en, n["id"]+": tooltip")
        require([n["cooldown"] for n in nodes if n.get("slot")] == [120,160,180,1200], "Gluttony cooldowns")
        for name in ("amber_marrow", "gluttony_core", "maw_cleaver", "bottomless_maw", "mark_of_gluttony"):
            size = 16 if name in ("amber_marrow", "gluttony_core") else 32
            with Image.open(assets/"textures/item"/(name+".png")) as image:
                require(image.size==(size,size) and image.getbbox(), name+": item")
        for slot,item in (("sin_relic","bottomless_maw"),("sin_mark","mark_of_gluttony")):
            require("sincrown:"+item in parsed[data.parent/"curios/tags/item"/(slot+".json")]["values"],item)
        require(recipes["charge_cleaver"]["result"]["components"]["sincrown:tooth_energy"]==100,"cleaver recharge")
        for key in ("gluttony_maw","gluttony_acid"):
            require(parsed[data/"damage_type"/(key+".json")]["scaling"]=="never",key)
            for tag in ("bypasses_armor","bypasses_cooldown"):
                values = parsed[data.parent/"minecraft/tags/damage_type"/(tag+".json")]["values"]
                require(("sincrown:"+key in values)==(key=="gluttony_acid" or tag=="bypasses_cooldown"),tag+key)
        require(sum(k.startswith("gluttony_") for k in events)==14,"Gluttony sounds")

    def check_wrath():
        nodes = parsed[data/"skill_trees/wrath.json"]["nodes"]
        keys = ("wrath_awakening blood_furnace blood_cleave hemorrhage_edge execution_verdict "
                "fissure_leap scorch_trail relentless_fury crimson_roar undying_ember blood_oath cataclysm_incarnate").split()
        roster = {n["id"]:n for n in nodes}
        require(set(roster)==set(keys) and len(nodes)==12, "Wrath roster")
        reference = [(0,0,0,1),(0,24,100,2)] + [(x,y,k,r) for x in (-52,0,52)
                     for y,k,r in ((48,100,2),(72,200,3),(96,300,3))] + [(0,122,1100,4)]
        for key,pos in zip(keys,reference):
            node = roster[key]
            require(tuple(node[n] for n in ("x","y","karma","rank"))==pos, "Wrath node: "+key)
        require({n["slot"]:(n["id"],n["cooldown"]) for n in nodes if n.get("slot")} ==
                {1:(keys[2],120),2:(keys[5],160),3:(keys[8],200),4:(keys[11],1200)}
                and all(n.get("action")==n["id"] for n in nodes if n.get("slot")), "Wrath casts")
        seen = set()
        for key in [*keys, "blood_cinder","wrath_core","cinder_greataxe","cinder_vambrace","mark_of_wrath"]:
            size = 16 if key in keys or key in ("blood_cinder","wrath_core") else 32
            if size == 32:
                require(f"item.sincrown.{key}.hint" in en, f"missing hint: {key}")
            with Image.open(assets/"textures"/("skill" if key in keys else "item")/(key+".png")) as im:
                require(im.mode=="RGBA" and im.size==(size,size), "Wrath sprite: "+key)
                a = np.asarray(im)
                require(set(np.unique(a[:,:,3]))=={0,255} and not np.any(a[a[:,:,3]==0,:3])
                        and a.tobytes() not in seen, "Wrath alpha or duplicate: "+key)
                seen.add(a.tobytes())
        require(parsed[assets/"models/item/cinder_greataxe.json"]["parent"]=="minecraft:item/handheld", "axe pose")
        for slot,item in (("sin_relic","cinder_vambrace"),("sin_mark","mark_of_wrath")):
            require("sincrown:"+item in parsed[resources/"data/curios/tags/item"/(slot+".json")]["values"], item)
        for name,size in {"plate":(116,32),"heart":(28,28),"flow":(98,4),"karma":(120,14),
                          "learned":(34,34),"title":(110,16)}.items():
            with Image.open(assets/"textures/gui"/f"wrath_{name}.png") as im:
                require(im.size==size and im.getbbox(), "Wrath HUD: "+name)
        for label in "furnace blood_shield embers boiling counter surge undying incarnate".split():
            require("hud.sincrown."+label in en, "Wrath HUD label: "+label)
        for name in "hollow cleave leap roar counter ember incarnate arc detonate".split():
            require("wrath_"+name in events, "Wrath sound: "+name)
        for key in ("wrath_pierce","wrath_flame"):
            need(data/"damage_type"/(key+".json"),key)
            for tag in ("bypasses_armor","bypasses_cooldown"):
                members = parsed[resources/"data/minecraft/tags/damage_type"/(tag+".json")]["values"]
                require(("sincrown:"+key in members) == (key=="wrath_pierce" or tag=="bypasses_cooldown"), tag+": "+key)

    def check_greed():
        nodes = parsed[data/"skill_trees/greed.json"]["nodes"]
        keys = ("greed_awakening treasure_sense plunder_hand bountiful_reap walking_vault midas_touch "
                "greedy_excavation secret_stash hoard_vortex scrap_alchemy merchant_tycoon golden_sovereignty").split()
        require(len(nodes) == 12 and {n["id"] for n in nodes} == set(keys), "incorrect Greed roster")
        for node in nodes:
            if node.get("slot"):
                require(node["id"] == node["action"], "Greed action/skill mismatch")
        for key in "might life guard haste mining".split():
            require(f"vault.sincrown.{key}" in en and f"vault.sincrown.{key}_value" in en, f"missing vault stat {key}")
        for key in "rush crown vault_target limited spend".split():
            require(f"hud.sincrown.{key}" in en, f"missing Greed HUD label {key}")
        require({n["slot"]: (n["action"], n["cooldown"]) for n in nodes if n.get("slot")} ==
                {1: (keys[2],160), 2: (keys[5],160), 3: (keys[8],240), 4: (keys[11],1200)}, "Greed active slots")
        seen = set()
        for key in [*keys, "greed_coin", "greed_core", "gilded_reaper", "gilded_monocle", "mark_of_greed"]:
            size = 16 if key in keys or key in ("greed_coin", "greed_core") else 32
            if size == 32:
                require(f"item.sincrown.{key}.hint" in en, f"missing hint: {key}")
            with Image.open(assets/"textures"/("skill" if key in keys else "item")/(key+".png")) as im:
                require(im.mode == "RGBA" and im.size == (size, size), f"Greed sprite size/format: {key}")
                a = np.array(im)
                require(set(np.unique(a[:,:,3])) == {0,255} and not np.any(a[a[:,:,3]==0,:3]),
                        f"bad Greed alpha: {key}")
                require(a.tobytes() not in seen, f"duplicate Greed sprite: {key}")
                seen.add(a.tobytes())
        require(parsed[assets/"models/item/gilded_reaper.json"]["parent"] == "minecraft:item/handheld", "reaper pose")
        for slot, item in (("sin_relic", "gilded_monocle"), ("sin_mark", "mark_of_greed")):
            require("sincrown:"+item in parsed[resources/"data/curios/tags/item"/(slot+".json")]["values"],
                    f"{item}: missing Curios tag")
        for cue in "coin ledger midas vortex fever pressure sovereignty allocate".split():
            require("greed_"+cue in events, f"missing Greed sound: {cue}")
            need(assets/"sounds"/f"greed_{cue}.ogg", cue)
        for key, size in {"vault":(320,228), "closed":(162,54), "fever":(100,4), "fever_frame":(116,10),
                          "learned":(34,34), "title":(110,16), "karma":(120,14), "button":(70,18), "step":(20,16)}.items():
            with Image.open(assets/"textures/gui"/f"greed_{key}.png") as im:
                require(im.size == size and im.getbbox(), f"bad Greed panel: {key}")

    def check_envy():
        data = resources / "data" / namespace
        nodes = parsed[data/"skill_trees/envy.json"]["nodes"]
        require(len(nodes)==len({n["icon"] for n in nodes})==12, "expected twelve distinct Envy glyphs")
        require({n["slot"] for n in nodes if n.get("slot")} == {1,2,3,4}, "missing active slot")
        pixels = set()

        def sprite(file, size):
            with Image.open(file) as image:
                raw = np.array(image.convert("RGBA"))
                require(image.size == (size,size), f"{file}: invalid sprite size")
                require(set(np.unique(raw[:,:,3])) == {0,255}, f"{file}: expected crisp alpha")
                require(not np.any(raw[raw[:,:,3]==0,:3]), f"{file}: colour outside alpha")
                require(raw.tobytes() not in pixels, f"{file}: duplicate artwork")
                pixels.add(raw.tobytes())

        for node in nodes:
            sprite(assets/local(node["icon"]),16)
        for item in ("shardblade_of_envy","mask_of_hollow_envy","mark_of_envy","rift_shard","envy_core"):
            need(assets/"models/item"/f"{item}.json", item)
            gear = item not in ("rift_shard","envy_core")
            sprite(assets/"textures/item"/f"{item}.png",32 if gear else 16)
            require(f"item.sincrown.{item}" in en, f"missing {item} name")
            if gear:
                require(f"item.sincrown.{item}.hint" in en, f"missing {item} tooltip")
        for slot, item in (("sin_relic","mask_of_hollow_envy"),("sin_mark","mark_of_envy")):
            tag = parsed[resources/"data/curios/tags/item"/f"{slot}.json"]
            require(f"sincrown:{item}" in tag["values"], f"{item}: missing Curios slot")
        for mob,size in (("shadow_mirror",64),("rift_stalker",64),("envy_sovereign",128)):
            need(assets/"geo"/f"{mob}.geo.json",mob)
            with Image.open(assets/"textures/entity"/f"{mob}_glowmask.png") as glow:
                require(glow.size==(size,size) and glow.getbbox(),f"{mob}: bad glow mask")
            clips = parsed[assets/"animations"/f"{mob}.animation.json"]["animations"]
            require(all(f"animation.{mob}.{key}" in clips for key in ("idle","slash")), f"{mob}: missing clip")
            require(f"entity.sincrown.{mob}" in en, f"{mob}: missing name")
        for label in ("ultimate","bounty","edge","swap"):
            require(f"hud.sincrown.{label}" in en, f"missing timer: {label}")
        for name in ("steal","mirror_shatter","shadow_swap","overload_warn","overload_burst","ultimate","resonance"):
            need(assets/"sounds"/f"envy_{name}.ogg",name)
            require("envy_"+name in events,f"missing sound registration: {name}")

    def check_rift():
        from art_pipeline.structure_builder import validate
        data = resources/"data"/namespace
        world = data/"worldgen"
        for path in (data/"structure").rglob("*.nbt"):
            check(path, validate, path, {"sincrown:"+b for b in blocks})
        name = "sincrown:mirror_rift"
        dimension = parsed[data/"dimension/mirror_rift.json"]
        require(dimension["type"]==dimension["generator"]["settings"]==
                dimension["generator"]["biome_source"]["biome"]==name, "rift generation references")
        require(parsed[data/"dimension_type/mirror_rift.json"]["effects"]==name,"sky effects")
        biome = parsed[world/"biome/mirror_rift.json"]
        env = assets/"textures/environment"
        with Image.open(env/"rift_sky.png") as sky:
            pixels = np.asarray(sky)
            require(sky.size == (1024, 512) and np.array_equal(pixels[:, 0], pixels[:, -1]) and
                    np.all(pixels[256] == list(biome["effects"]["fog_color"].to_bytes(3, "big"))),
                    "rift sky seam or fog color")
        require(parsed[env/"rift_eyes.png.mcmeta"]["texture"] == {"blur": True, "clamp": True},
                "rift eye atlas filtering")
        with Image.open(env/"rift_eyes.png") as eyes:
            require(eyes.mode == "RGBA" and eyes.size == (1536, 1664), "rift eye atlas dimensions")
            alpha = np.asarray(eyes.getchannel("A"))
            require(not alpha[560, 768] and np.all(alpha[1370:1446, 220:292] == 255),
                    "obstructed aperture or missing moving pupil")
            cells = [eyes.crop((x, y, x+256, y+256)) for y in (1152, 1408) for x in range(512, 1536, 256)]
            require(all(cell.getbbox() for cell in cells) and len({c.tobytes() for c in cells}) == 8,
                    "missing or duplicate eye, eyelid or blood layer")
        require(biome["effects"]["ambient_sound"]=="sincrown:mirror_ambient","ambient event")
        spawns={entry["type"] for entry in biome["spawners"]["monster"]}
        for reg, ref in (("noise_settings","mirror_rift"),("density_function","islands"),("noise","rift_shards"),
                         ("configured_feature","mirror_crystals"),("placed_feature","mirror_crystals")):
            need(world/reg/(ref+".json"),reg)
        for n in ("mirror_watchtower","mirror_sanctum"):
            key = "sincrown:"+n
            need(data/"structure"/(n+".nbt"), n)
            require(parsed[world/"structure_set"/(n+".json")]["structures"][0]["structure"]==key,"structure set "+n)
            start=parsed[world/"structure"/(n+".json")]
            require(start["start_pool"]==key and start["biomes"]==name and start["size"]>0,"structure start "+n)
            pool=parsed[world/"template_pool"/(n+".json")]
            require(pool["elements"][0]["element"]["location"]==key,"template "+n)
        pool=parsed[data/"loot_table/chests/mirror_watchtower.json"]["pools"][0]
        require(pool["rolls"]==1 and pool["entries"]==[{"type":"minecraft:item","name":"sincrown:shattered_mirror_core"}]
                and not pool.get("conditions"),"tower core not guaranteed")
        for n in ("mirror_stone","mirror_stone_bricks","fractured_emerald_crystal","mirror_pillar","mirror_summon_altar","mirror_portal"):
            need(assets/"blockstates"/(n+".json"),n)
            if n!="mirror_portal": need(assets/"models/item"/(n+".json"),n)
            if n not in ("mirror_portal","mirror_summon_altar"): need(data/"loot_table/blocks"/(n+".json"),n)
            require("block.sincrown."+n in en,"missing block label: "+n)
        for n,width in (("block/mirror_portal",16),("item/mirror_rift_key",32),("item/shattered_mirror_core",32)):
            path=assets/"textures"/(n+".png")
            need(path.with_suffix(".png.mcmeta"),n)
            with Image.open(path) as image:
                require(image.width==width and image.height>=width*4,"bad strip "+n)
                frames=np.asarray(image).reshape(-1,width,width,4)
                require(len({f.tobytes() for f in frames})>=4,"static strip "+n)
                if width==16: require(np.all((frames[...,3]>0)&(frames[...,3]<255)),"opaque portal")
        for mob,drop,actions in (("hollow_stalker","hollow_mirror_shard",("attack_mimic",)),
                                 ("mirror_sentinel","mirror_plate",("shield_bash","halberd_sweep"))):
            require("sincrown:"+mob in spawns and "entity.sincrown."+mob in en,"unregistered native "+mob)
            require("sincrown:"+drop in strings(parsed[data/"loot_table/entities"/(mob+".json")]),"loot "+mob)
            need(assets/"models/item"/(mob+"_spawn_egg.json"),mob)
            need(assets/"geo"/(mob+".geo.json"),mob)
            with Image.open(assets/"textures/entity"/(mob+"_glowmask.png")) as glow:
                require(glow.size==(64,64) and glow.getbbox(), "invalid glow "+mob)
            clips=parsed[assets/"animations"/(mob+".animation.json")]["animations"]
            for clip in ("idle","walk",*actions):
                require(f"animation.{mob}.{clip}" in clips, "missing action "+clip)
        for n in ("mirror_stone","mirror_rift_key"):
            recipe=parsed[data/"recipe"/(n+".json")]
            require(all(i["item"].startswith("minecraft:") for i in recipe["key"].values()),"circular recipe "+n)

    def check_realm(realm, bricks, islands, noise, cluster, feature, towers, altar, seal, supplies, portal, strips, ambient, sky_name):
        world = data/"worldgen"
        key = f"sincrown:{realm}"
        dimension = parsed[data/f"dimension/{realm}.json"]
        generator = dimension["generator"]
        require(key == dimension["type"] == generator["settings"] == generator["biome_source"]["biome"] ==
                parsed[data/f"dimension_type/{realm}.json"]["effects"], "dimension wiring")
        biome = parsed[world/f"biome/{realm}.json"]
        require(biome["effects"]["ambient_sound"] == f"sincrown:{ambient}", "ambient loop")
        require(f"sincrown:{feature}" in strings(biome["features"]) and
                parsed[world/f"placed_feature/{feature}.json"]["feature"] == f"sincrown:{feature}" and
                f"sincrown:{cluster}" in strings(parsed[world/f"configured_feature/{feature}.json"]), "crystal placement")
        settings = parsed[world/f"noise_settings/{realm}.json"]
        require(f"sincrown:{bricks}" in strings(settings["surface_rule"]) and
                f"sincrown:{islands}" in strings(settings["noise_router"]["final_density"]) and
                f"sincrown:{noise}" in strings(parsed[world/f"density_function/{islands}.json"]), "island density")
        need(world/f"noise/{noise}.json", key)
        check_realm_assets(key, biome, towers, altar, seal, supplies, portal, strips, sky_name)
        return biome

    def check_realm_assets(key, biome, towers, altar, seal, supplies, portal, strips, sky_name):
        world = data/"worldgen"
        with Image.open(assets/f"textures/environment/{sky_name}.png") as im:
            sky = np.asarray(im)
            high_res = key in ("sincrown:crimson_garden", "sincrown:sunken_treasury", "sincrown:cinder_fissure")
            expected = (2048, 1024) if high_res else (1024, 512)
            require(im.size == expected and np.array_equal(sky[:,0], sky[:,-1]) and
                    np.all(sky[im.height//2] == list(biome["effects"]["fog_color"].to_bytes(3,"big"))), "sky seam or horizon")
        for name in (towers, altar):
            need(data/"structure"/(name+".nbt"), name)
            start = parsed[world/"structure"/(name+".json")]
            spread = parsed[world/"structure_set"/(name+".json")]
            pool = parsed[world/"template_pool"/(name+".json")]
            element = pool["elements"][0]["element"]
            if key in ("sincrown:slumber_realm", "sincrown:crimson_garden"):
                require(start["type"] == "minecraft:jigsaw" and start["start_height"] == {"absolute": 64}
                        and "project_start_to_heightmap" not in start and start["size"] == 1,
                        f"{name}: expected one jigsaw at Y=64")
                require(len(pool["elements"]) == 1 and pool["elements"][0]["weight"] > 0
                        and pool["fallback"] == "minecraft:empty" and element["element_type"] == "minecraft:single_pool_element",
                        f"{name}: expected a single template")
                placement = spread["placement"]
                require(len(spread["structures"]) == 1 and spread["structures"][0]["weight"] > 0
                        and placement["type"] == "minecraft:random_spread" and placement["spacing"] > placement["separation"] >= 0,
                        f"{name}: invalid structure set")
            require("sincrown:"+name == start["start_pool"] == element["location"] == spread["structures"][0]["structure"]
                    and element["projection"]=="rigid" and start["biomes"]==key and start["size"]>0, "jigsaw: "+name)
            if name == towers:
                zone = spread["placement"]["exclusion_zone"]
                require(zone["other_set"]==f"sincrown:{altar}" and zone["chunk_count"]>0,"tower exclusion")
        table = parsed[data/f"loot_table/chests/{towers}.json"]
        require(table["type"] == "minecraft:chest" and not table.get("functions")
                and table["pools"][0] == {"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"sincrown:{seal}"}]}
                and f"sincrown:{seal}" not in strings(table["pools"][1:]) and
                supplies <= set(strings(table["pools"][1])), "seal or supply pool")
        require(parsed[assets/f"models/block/{portal}.json"]["render_type"]=="minecraft:translucent", "opaque portal model")
        for name,width in strips:
            path = assets/"textures"/(name+".png")
            require(parsed[path.with_suffix(".png.mcmeta")]["animation"]["frametime"]>0, "strip timing")
            with Image.open(path) as im:
                require(im.size==(width,width*16) and im.mode=="RGBA", "strip size "+name)
                frames = np.asarray(im).reshape(16,width,width,4)
                require(len({f.tobytes() for f in frames})>=8,"static strip "+name)
                if width==16: require(np.all((frames[...,3]>0)&(frames[...,3]<255)), "translucent strip alpha: "+name)

    def check_firmament():
        from art_pipeline import firmament_structures as sites
        sites.validate(registered={"sincrown:"+b for b in firmament_blocks})
        natives = {"sincrown:"+firmament_types[k] for k in ("GUARD", "CANTOR")}
        biome = parsed[data/"worldgen/biome/inverted_firmament.json"]
        require(natives == {v["type"] for v in biome["spawners"]["monster"]} ==
                set(parsed[data/"tags/entity_type/sin_seed/pride.json"]["values"]), "Pride hosts")
        require(parsed[data/"dimension/inverted_firmament.json"]["generator"]["type"] == "sincrown:firmament_islands"
                and 'register("firmament_return",' in source("firmament/FirmamentPortal")
                and 'new FirmamentSky()' in source("client/SinCrownClient"), "Firmament wiring")
        with Image.open(assets/"textures/environment/firmament_sky.png") as sky:
            require(sky.size==(1024,512) and sky.crop((0,0,1,512)).tobytes()==sky.crop((1023,0,1024,512)).tobytes(), "sky seam")
        for locale in ("en_us","zh_cn"):
            pages = parsed[assets/f"patchouli_books/apocalypse_book/{locale}/entries/inverted_firmament.json"]["pages"]
            require({p["entity"] for p in pages if "entity" in p}==natives and any(p.get("enable_visualize") and
                    p["multiblock"]["mapping"]=={"0":"sincrown:firmament_portal_frame","F":"sincrown:firmament_portal_frame"}
                    for p in pages), "Firmament projection and natives")

    def check_garden():
        from art_pipeline import garden_structures
        key = "sincrown:crimson_garden"
        dimension = parsed[data/"dimension/crimson_garden.json"]
        generator = dimension["generator"]
        dim_type = parsed[data/"dimension_type/crimson_garden.json"]
        require(dimension["type"] == dim_type["effects"] == key and dim_type["min_y"] == 0
                and dim_type["height"] == 192 and generator["type"] == "sincrown:garden_terraces"
                and generator["biome_source"] == {"type": "minecraft:fixed", "biome": key}, "Garden dimension wiring")
        realm = source("garden/GardenRealm")
        client = source("client/SinCrownClient")
        require('GENERATORS.register("garden_terraces",' in realm and 'register("garden_return",' in source("garden/GardenPortal")
                and 'register(SinCrown.id("crimson_garden"), new RiftSky("garden_sky"))' in client
                and "GardenPetals::emit" in client and "GardenMobFx::render" in client, "Garden registration")
        frame = recipes["garden_frame"]
        require(frame["result"]["count"] == 4 and sorted(x["item"] for x in frame["ingredients"]) ==
                ["minecraft:deepslate_bricks"]*4 + ["minecraft:obsidian"]*4 + ["minecraft:rose_bush"], "frame cost or yield")
        require(recipes["garden_key"]["result"].get("count", 1) == 1, "garden key yield")
        biome = parsed[data/"worldgen/biome/crimson_garden.json"]
        spawns = biome["spawners"]["monster"]
        hosts = {"sincrown:porcelain_dancer", "sincrown:thorn_siren"}
        require({s["type"] for s in spawns} == hosts and all(s["weight"] > 0 and 1 <= s["minCount"] <= s["maxCount"]
                for s in spawns) and set(parsed[data/"tags/entity_type/sin_seed/lust.json"]["values"]) == hosts,
                "Garden spawn or Lust seed pool")
        supplies = {"minecraft:"+k for k in ("amethyst_shard", "string", "iron_ingot", "gold_ingot", "bread")}
        strips = (("block/garden_portal", 16), ("item/garden_key", 32), ("item/vow_seal", 32))
        check_realm_assets(key, biome, "rose_pavilion", "crimson_theater", "vow_seal", supplies,
                           "garden_portal", strips, "garden_sky")
        for name in ("rose_pavilion", "crimson_theater"):
            garden_structures.validate(data/"structure"/(name+".nbt"), {"sincrown:"+b for b in blocks})
        require("AutoGlowingGeoLayer" in source("client/NativeRenderer"), "missing Garden glow layer")
        for mob, drop, moves in (("porcelain_dancer", "porcelain_silk", {"charge": 16, "dash": 6, "stun": 40}),
                                 ("thorn_siren", "thorn_petal", {"cast": 24, "interrupt": 16})):
            loot = parsed[data/f"loot_table/entities/{mob}.json"]
            require(loot["type"] == "minecraft:entity" and "sincrown:"+drop in strings(loot), mob+": missing material")
            for suffix in ("", "_glowmask"):
                with Image.open(assets/f"textures/entity/{mob}{suffix}.png") as im:
                    require(im.size == (64, 64) and im.getbbox(), mob+suffix)
            with Image.open(assets/f"textures/item/{mob}_spawn_egg.png") as egg:
                require(egg.size == (16, 16) and egg.getbbox(), mob+": egg")
            animations = parsed[assets/f"animations/{mob}.animation.json"]["animations"]
            require(set(animations) == {f"animation.{mob}.{action}" for action in ("idle", "walk", *moves)}
                    and all(clip["loop"] == name.endswith((".idle", ".walk")) for name, clip in animations.items()),
                    mob+": invalid actions or loops")
            for action, ticks in moves.items():
                require(animations[f"animation.{mob}.{action}"]["animation_length"]*20 == ticks, f"{mob}: {action} timing")
        cues = ("open travel guide seal dancer_charge dancer_dash dancer_stun siren_cast siren_shot snare interrupt "
                "ambient ambient_addition").split()
        require({k for k in events if k.startswith("garden_")} == {"garden_"+c for c in cues}, "Garden sounds")
        for name in ("envy", "greed", "wrath", "gluttony", "sloth"):
            require("combo.sincrown.lust_" + name in en, "Lust resonance: " + name)

    def check_asmodeus():
        require("GardenBossFx::hud" in source("client/SinCrownClient") and
                "GardenBossFx.render(" in source("client/SanctumFx"), "missing theater warnings")
        # Most action labels are selected dynamically and never appear as literal translatable keys.
        for field in ("phase1 phase2 phase3 decoys censers curtain waltz bow strangle stagger1 stagger2 "
                      "sheltered uncovered interrupt strangle_warning reward busy").split():
            key = "garden.sincrown." + field
            arity = {"decoys": 2, "censers": 3, "busy": 0}.get(field, 0 if field.startswith("phase") else 1)
            for lang in (en, zh):
                args = re.findall(r"%(?:([0-9]+)[$])?s", lang[key].replace("%%", ""))
                require(sorted(int(arg or i) for i, arg in enumerate(args, 1)) == list(range(1, arity + 1)),
                        f"{key}: wrong action arguments")
        tags = [parsed[resources/f"data/{namespace}/tags/entity_type/bosses.json"]["values"]
                for namespace in ("c", "sincrown")]
        for field in ("BOSS", "DECOY", "CENSER"):
            mob = garden_types[field]
            require(all(("sincrown:"+mob in tag) == (field == "BOSS") for tag in tags), f"{mob}: boss immunity")
            require(mob+"_spawn_egg" not in items and not (data/f"loot_table/entities/{mob}.json").exists(),
                    f"{mob}: unexpected spawn egg or entity loot")
            geo, = parsed[assets/f"geo/{mob}.geo.json"]["minecraft:geometry"]
            size = 128 if field == "BOSS" else 64
            require(geo["description"]["texture_width"] == geo["description"]["texture_height"] == size and
                    all(b.get("cubes") for b in geo["bones"]), f"{mob}: atlas or empty bone")
            for suffix in (".png", "_glowmask.png"):
                with Image.open(assets/"textures/entity"/(mob+suffix)) as im:
                    require(im.size == (size, size) and im.mode == "RGBA" and im.getbbox(), f"{mob}: {suffix}")
            if field == "BOSS":
                require(len(geo["bones"]) == 24, "Asmodeus anatomy")
        cues = "summon decoys break absorb censers curtain stagger waltz bow strangle phase death".split()
        require({name for name in events if name.startswith("asmodeus_")} == {"asmodeus_"+cue for cue in cues},
                "Asmodeus sound events")
        sounds = source("registry/ModSounds")
        for cue in cues:
            require(f'Map.entry("{cue}", new LayeredCue(register("asmodeus_{cue}"), SoundEvents.' in sounds,
                    f"asmodeus_{cue}: missing vanilla layer")

    def check_lucifer():
        upgrade = recipes["ascend_blade"]
        require(upgrade["type"] == "minecraft:smithing_transform" and
                [upgrade[slot]["item"] for slot in ("template", "base", "addition")] ==
                ["sincrown:pride_core", "sincrown:broken_crown_blade", "sincrown:crown_gold_flake"] and
                upgrade["result"] == {"id":"sincrown:broken_crown_blade", "components":{"sincrown:ascended":True}},
                "invalid permanent ascension")
        require("sincrown:mark_of_pride" in parsed[resources/"data/curios/tags/item/sin_mark.json"]["values"], "mark slot")
        for locale in ("zh_cn", "en_us"):
            pages = parsed[assets/f"patchouli_books/apocalypse_book/{locale}/entries/lucifer.json"]["pages"]
            require({p["entity"] for p in pages if p["type"]=="patchouli:entity"} ==
                    {"sincrown:"+firmament_types[k] for k in ("BOSS","MIRROR","CORE")}, "Lucifer guide previews")
        require("LuciferFx::hud" in source("client/SinCrownClient") and
                "LuciferFx.render(" in source("client/SanctumFx"), "missing court warnings")
        # Most action labels are selected dynamically and never appear as literal translatable keys.
        for field in ("phase1 phase2 phase3 mirrors cores skyfall sweep imbalance judgment stagger1 stagger2 "
                      "sheltered uncovered interrupt judgment_warning reward busy").split():
            key = "firmament.sincrown." + field
            arity = {"mirrors": 2, "cores": 3, "busy": 0}.get(field, 0 if field.startswith("phase") else 1)
            for lang in (en, zh):
                args = re.findall(r"%(?:([0-9]+)[$])?s", lang[key].replace("%%", ""))
                require(sorted(int(arg or i) for i, arg in enumerate(args, 1)) == list(range(1, arity + 1)),
                        f"{key}: wrong action arguments")
        tags = [parsed[resources/f"data/{namespace}/tags/entity_type/bosses.json"]["values"]
                for namespace in ("c", "sincrown")]
        for field in ("BOSS", "MIRROR", "CORE"):
            mob = firmament_types[field]
            require(all(("sincrown:"+mob in tag) == (field == "BOSS") for tag in tags), f"{mob}: boss immunity")
            require(mob+"_spawn_egg" not in items and not (data/f"loot_table/entities/{mob}.json").exists(),
                    f"{mob}: unexpected spawn egg or entity loot")
            geo, = parsed[assets/f"geo/{mob}.geo.json"]["minecraft:geometry"]
            size = 128 if field == "BOSS" else 64
            require(geo["description"]["texture_width"] == geo["description"]["texture_height"] == size and
                    all(b.get("cubes") for b in geo["bones"]), f"{mob}: atlas or empty bone")
            for suffix in (".png", "_glowmask.png"):
                with Image.open(assets/"textures/entity"/(mob+suffix)) as im:
                    require(im.size == (size, size) and im.mode == "RGBA" and im.getbbox(), f"{mob}: {suffix}")
            if field == "BOSS":
                require(len(geo["bones"]) == 24, "Lucifer anatomy")
        cues = "summon mirrors break absorb cores skyfall stagger sweep imbalance judgment phase death".split()
        require({name for name in events if name.startswith("lucifer_")} == {"lucifer_"+cue for cue in cues},
                "Lucifer sound events")
        sounds = source("registry/ModSounds")
        for cue in cues:
            require(f'Map.entry("{cue}", new LayeredCue(register("lucifer_{cue}"), SoundEvents.' in sounds,
                    f"lucifer_{cue}: missing vanilla layer")

    def check_slumber():
        key = "sincrown:slumber_realm"
        dimension = parsed[data/"dimension/slumber_realm.json"]
        generator = dimension["generator"]
        dim_type = parsed[data/"dimension_type/slumber_realm.json"]
        require(dim_type["min_y"] == 0 and dim_type["height"] == 192, "SlumberIslands vertical range")
        require(dimension["type"] == dim_type["effects"] == key
                and generator["type"] == "sincrown:slumber_islands"
                and generator["biome_source"] == {"type": "minecraft:fixed", "biome": key}, "dimension wiring")
        require('GENERATORS.register("slumber_islands",' in source("slumber/SlumberRealm") and
                'register(SinCrown.id("slumber_realm"), new RiftSky("slumber_sky"))' in source("client/SinCrownClient"),
                "Slumber generator or sky binding")
        biome = parsed[data/"worldgen/biome/slumber_realm.json"]
        spawns = biome["spawners"]["monster"]
        natives = {"sincrown:"+slumber_types[field] for field in ("KEEPER", "WEAVER")}
        require({s["type"] for s in spawns} == natives and all(s["weight"] > 0 and
                1 <= s["minCount"] <= s["maxCount"] for s in spawns), "Slumber monster spawns")
        require(set(parsed[data/"tags/entity_type/sin_seed/sloth.json"]["values"]) == natives, "Sloth seed hosts")
        supplies = {"minecraft:amethyst_shard", "minecraft:phantom_membrane", "minecraft:iron_ingot",
                    "minecraft:gold_ingot", "minecraft:bread"}
        strips = (("block/slumber_portal", 16), ("block/rising_cloud", 16),
                  ("item/slumber_key", 32), ("item/clockwork_seal", 32))
        check_realm_assets(key, biome, "stopped_clocktower", "eternal_belfry", "clockwork_seal", supplies,
                           "slumber_portal", strips, "slumber_sky")
        for lang in (en, zh):
            for key in ("tree.sincrown.sloth_gift", "live.sincrown.task7_sloth"):
                require(not re.search("dormant|尚未苏醒|尚在沉睡|debug.only|仅调试", lang[key], re.I),
                        f"{key}: obsolete Slumber guidance")
        for label in ("biome.sincrown.slumber_realm", "dimension.sincrown.slumber_realm",
                      "slumber.sincrown.seals", "slumber.sincrown.frame",
                      "slumber.sincrown.unsafe", "way.sincrown.stopped_clocktower", "way.sincrown.eternal_belfry"):
            require(label in en and label in zh, f"missing Slumber translation: {label}")

    def check_slumber_art():
        texture = parsed[assets/"textures/environment/slumber_sky.png.mcmeta"]["texture"]
        require(texture.get("blur") is True and texture.get("clamp", False) is False, "Slumber sky filtering")
        for block, turns in (("slumber_pillar", {"x": (90, 90), "y": (0, 0), "z": (90, 0)}),
                             ("slumber_portal", {"x": (0, 0), "z": (0, 90)})):
            variants = parsed[assets/f"blockstates/{block}.json"]["variants"]
            require({k.removeprefix("axis="): (v.get("x", 0), v.get("y", 0)) for k, v in variants.items()} == turns,
                    f"{block}: axis rotations")
        for name in ("sleep_cloud", "rising_cloud"):
            require(parsed[assets/f"models/block/{name}.json"]["render_type"] == "minecraft:translucent", name)
        crystal, = parsed[assets/"models/block/slumber_crystal.json"]["elements"]
        require(crystal["from"] == [0, 0, 0] and crystal["to"] == [16, 16, 16] and crystal.get("shade") is False
                and set(crystal["faces"]) == {"up", "down", "north", "south", "east", "west"}
                and re.search(r'"slumber_crystal"[^;]*\.lightLevel\(\w+\s*->\s*(?:[1-9]|1[0-5])\)',
                              source("slumber/SlumberRealm")), "slumber_crystal must be a luminous full cube")
        for mob, entity, actions, materials in (
                ("clockwork_dreamkeeper", "ClockworkDreamkeeper", {"windup": "WINDUP", "slam": "SLAM",
                 "stagger": "EXPOSED"}, {"copper_ingot", "clock"}),
                ("veil_dreamweaver", "VeilDreamweaver", {"cast": "CAST"}, {"string", "phantom_membrane"})):
            loot = parsed[data/f"loot_table/entities/{mob}.json"]
            entries = [e for pool in loot["pools"] for e in pool["entries"]]
            require(loot["type"] == "minecraft:entity" and all(e["type"] == "minecraft:item" for e in entries)
                    and {e["name"] for e in entries} == {"minecraft:"+m for m in materials}, f"{mob}: vanilla loot")
            for ext in (".png", "_glowmask.png"):
                with Image.open(assets/f"textures/entity/{mob}{ext}") as im:
                    require(im.size == (64, 64) and im.getbbox(), mob+ext)
            clips = parsed[assets/f"animations/{mob}.animation.json"]["animations"]
            require(set(clips) == {f"animation.{mob}.{name}" for name in ("idle", "walk", "death", *actions)}
                    and all(clip["loop"] == name.endswith((".idle", ".walk")) for name, clip in clips.items()),
                    f"{mob}: clips or loop flags")
            ticks = dict(re.findall(r'\b([A-Z_]+)\s*=\s*(\d+)\b', source("slumber/"+entity)))
            for name, field in actions.items():
                require(clips[f"animation.{mob}.{name}"]["animation_length"] * 20 == int(ticks[field]),
                        f"{mob}: {name} duration does not match server ticks")
        cues = "ambient ambient_addition cloud lift keeper_wind keeper_slam keeper_break weaver_cast bubble_pop resonance"
        require({name for name in events if name.startswith("slumber_")} == {"slumber_"+cue for cue in cues.split()},
                "Slumber sound events")

    def check_banquet_sky():
        # Validate the bindings even on build hosts without a graphics context.
        core = assets / "shaders/core"
        program = parsed[core / "banquet_maw.json"]
        for stage, suffix in (("vertex", "vsh"), ("fragment", "fsh")):
            require(program[stage] == "sincrown:banquet_maw", f"maw {stage} namespace")
            need(core / f"banquet_maw.{suffix}", "banquet_maw.json")
        require([s["name"] for s in program["samplers"]] == ["Sampler0", "NoiseSampler"], "maw texture slots")
        uniforms = {u["name"]: (u["type"], u["count"]) for u in program["uniforms"]}
        require(uniforms.get("ModelViewMat") == uniforms.get("ProjMat") == ("matrix4x4", 16)
                and uniforms.get("MawTime") == ("float", 1), "maw transform or clock")
        env = assets / "textures/environment"
        for name in ("banquet_sky", "banquet_maw_noise"):
            texture_meta = parsed[env / f"{name}.png.mcmeta"]["texture"]
            require(texture_meta.get("blur") is True and texture_meta.get("clamp", False) is False,
                    f"{name} must use linear filtering and repeat")
        with Image.open(env / "banquet_maw_noise.png") as im:
            require(im.size == (256, 256) and im.mode == "RGBA" and all(lo < hi for lo, hi in im.getextrema()),
                    "expected four nonconstant maw noise channels")

    def check_banquet():
        check_banquet_sky()
        biome = check_realm("rot_banquet", "banquet_bricks", "banquet_plateaus", "banquet_rifts",
                "amber_honey_cluster", "amber_honey_crystals", "banquet_cellar", "star_feast_sanctum", "feast_seal",
                {"sincrown:honey_chitin","sincrown:gilded_marrow_ingot"}, "banquet_portal",
                (("block/banquet_portal",16),("item/banquet_key",32)), "banquet_ambient", "banquet_sky")
        for name,price in (("feast_seal",120),("honey_chitin",36),("gilded_marrow_ingot",40)):
            require("sincrown:"+name in parsed[data/"tags/item/greed"/f"value_{price}.json"]["values"], "valuation "+name)
            with Image.open(assets/"textures/item"/(name+".png")) as im: require(im.size==(16,16),name)
        spawns={s["type"] for s in biome["spawners"]["monster"] if s["weight"]>0}
        for mob,drop,actions in (("honeycomb_grub","honey_chitin","crawl acid_spit honey_burst"),
                                 ("maw_attendant","gilded_marrow_ingot","prowl gorge choke")):
            require("sincrown:"+mob in spawns and "sincrown:"+drop in strings(parsed[data/"loot_table/entities"/(mob+".json")]), mob)
            for ext in (".png","_glowmask.png"):
                with Image.open(assets/"textures/entity"/(mob+ext)) as im: require(im.size==(64,64) and im.getbbox(),mob)
            clips = parsed[assets/"animations"/(mob+".animation.json")]["animations"]
            require(set(clips)=={f"animation.{mob}.{name}" for name in ("idle "+actions).split()},mob+" clips")
        for cue in ("grub_idle grub_hurt grub_spit grub_burst attendant_idle attendant_hurt attendant_death "
                    "attendant_gorge attendant_choke banquet_resonance banquet_ambient banquet_ambient_addition").split():
            require(cue in events, "missing cue " + cue)

    def check_fissure():
        biome = check_realm("cinder_fissure", "fissure_bricks", "fissure_plateaus", "fissure_faults",
                "blood_crystal_cluster", "blood_crystals", "slag_bastion", "anvil_sanctum", "blood_seal",
                {"sincrown:ember_slag","sincrown:ashen_ingot","minecraft:blaze_powder"}, "cinder_portal",
                (("block/cinder_portal",16),("item/fissure_key",32)), "fissure_ambient", "fissure_sky")
        settings = parsed[data/"worldgen/noise_settings/cinder_fissure.json"]
        require(settings["default_block"]["Name"] == "minecraft:basalt" and settings["default_fluid"]["Name"] == "minecraft:lava", "basalt / lava")
        for name,price in (("blood_seal",120),("ember_slag",36),("ashen_ingot",40)):
            require("sincrown:"+name in parsed[data/"tags/item/greed"/f"value_{price}.json"]["values"], "valuation "+name)
            with Image.open(assets/"textures/item"/(name+".png")) as im: require(im.size==(16,16),name)
        spawns={s["type"] for s in biome["spawners"]["monster"] if s["weight"]>0}
        for mob,drop,actions in (("blister_leech","ember_slag","crawl blister_spit rupture_swell"),
                                 ("maw_stalker","ashen_ingot","prowl feral_pounce jaw_lock")):
            require("sincrown:"+mob in spawns and "sincrown:"+drop in strings(parsed[data/"loot_table/entities"/(mob+".json")]), mob)
            for ext in (".png","_glowmask.png"):
                with Image.open(assets/"textures/entity"/(mob+ext)) as im: require(im.size==(64,64) and im.getbbox(),mob)
            clips = parsed[assets/"animations"/(mob+".animation.json")]["animations"]
            require(set(clips)=={f"animation.{mob}.{name}" for name in ("idle "+actions).split()},mob+" clips")
        for cue in ("resonance_wrath_envy resonance_wrath_greed fissure_ambient blister_leech_idle blister_leech_hurt "
                    "blister_leech_spit blister_leech_rupture maw_stalker_idle maw_stalker_hurt maw_stalker_lock "
                    "maw_stalker_pounce maw_stalker_death").split(): require(cue in events,"missing cue "+cue)

    def check_belphegor():
        tags = parsed[resources/"data/c/tags/entity_type/bosses.json"]["values"]
        for field in ("BOSS", "CORE", "PROXY"):
            mob = slumber_types[field]
            require(("sincrown:"+mob in tags) == (field == "BOSS"), f"{mob}: c:bosses membership")
            require(mob+"_spawn_egg" not in items and not (data/f"loot_table/entities/{mob}.json").exists(),
                    f"{mob}: unexpected spawn egg or entity loot")
            geo, = parsed[assets/f"geo/{mob}.geo.json"]["minecraft:geometry"]
            size = 128 if field == "BOSS" else 64
            require(geo["description"]["texture_width"] == size and all(b.get("cubes") for b in geo["bones"]),
                    f"{mob}: atlas or empty bone")
            if field == "BOSS":
                require(len(geo["bones"]) == 24, "Belphegor anatomy")

    def check_belphegor_sounds():
        cues = "summon press bubbles nap delegate break wake pressure smash exhausted roll death".split()
        require({name for name in events if name.startswith("belphegor_")} == {"belphegor_"+cue for cue in cues},
                "Belphegor sound events")
        sounds = source("registry/ModSounds")
        for cue in cues:
            require(f'Map.entry("{cue}", new SlothCue(register("belphegor_{cue}"), SoundEvents.' in sounds,
                    f"belphegor_{cue}: missing vanilla sound layer or mismatched key")

    def check_beelzebub():
        from art_pipeline.banquet_boss import check_motion
        boss = "star_eater_beelzebub"
        for ns in ("c", "sincrown"):
            require("sincrown:"+boss in parsed[resources/f"data/{ns}/tags/entity_type/bosses.json"]["values"], ns+" boss tag")
        for mob in (boss, "star_morsel", "gastric_gland"):
            size = 128 if mob==boss else 64
            for suffix in ("", "_glowmask"):
                with Image.open(assets/f"textures/entity/{mob}{suffix}.png") as im:
                    require(im.size==(size,size) and im.getbbox(), mob+suffix)
            clips = parsed[assets/f"animations/{mob}.animation.json"]["animations"]
            require(f"animation.{mob}.idle" in clips, mob+" idle")
        geo = parsed[assets/f"geo/{boss}.geo.json"]["minecraft:geometry"][0]
        require(len(geo["bones"])==24 and all(b.get("cubes") for b in geo["bones"]), "Beelzebub anatomy")
        clips = parsed[assets/f"animations/{boss}.animation.json"]["animations"]
        names = "idle walk bite_sweep acid_slam vacuum_feast gastric_boil star_lunge exposed_maw stagger".split()
        require(set(clips)=={f"animation.{boss}.{k}" for k in names}, "Beelzebub clips")
        check_motion(geo,clips)
        for name in "summon bite_sweep vacuum_feast gastric_boil regurgitate bite stagger rage death".split():
            cue = "beelzebub_"+name
            key = "subtitles.sincrown."+cue
            require(events[cue]["subtitle"]==key and en[key] and zh[key], cue+" subtitles")
            wave = check_ogg(assets/f"sounds/{cue}.ogg")
            require(wave.shape[1]==1, cue+" must be mono")
            if name in ("gastric_boil", "vacuum_feast"):
                require(wave.shape[0]==264600 and clips[f"animation.{boss}.{name}"]["animation_length"]==6,
                        cue+" must match 120 ticks")

    def check_behemoth():
        from art_pipeline.fissure_boss import check_motion
        boss = "blood_furnace_behemoth"
        require("sincrown:"+boss in parsed[resources/"data/c/tags/entity_type/bosses.json"]["values"], "Moloch boss tag")
        for mob in (boss,"boiling_vesicle","flesh_pylon"):
            size = 128 if mob==boss else 64
            with Image.open(assets/f"textures/entity/{mob}_glowmask.png") as mask:
                require(mask.size==(size,size) and mask.getbbox(), mob+" mask")
            need(assets/f"animations/{mob}.animation.json", mob)
        geo = parsed[assets/f"geo/{boss}.geo.json"]["minecraft:geometry"][0]
        names = {b["name"] for b in geo["bones"] if b.get("cubes")}
        expected = set("root belly thorax spine flue chains eye_left eye_right rib_left rib_right heart hammer_arm anvil socket".split())
        for part,count in (("tendril",3),("leg",4),("pipe",3)):
            expected.update(f"{part}_{i}" for i in range(count))
        require(len(geo["bones"])==24 and expected==names,"Moloch anatomy")
        clips = parsed[assets/f"animations/{boss}.animation.json"]["animations"]
        keys = "idle crawl anvil_smash claw_impale self_flay umbilical_drain blood_eruption feral_lunge staggered".split()
        require(set(clips)=={f"animation.{boss}.{k}" for k in keys},"Moloch clips")
        drain = clips[f"animation.{boss}.umbilical_drain"]
        require(drain["animation_length"]==6 and {"rib_left","rib_right","heart"}<=drain["bones"].keys(),
                "Moloch: chest must open over 120 ticks")
        check_motion(geo,clips)
        for name in "summon self_flay anvil_smash umbilical_drain sever blood_eruption bite stagger death".split():
            cue = "wrath_boss_"+name
            require(cue in events and "subtitles.sincrown."+cue in en, "missing cue "+cue)
        require(check_ogg(assets/"sounds/wrath_boss_umbilical_drain.ogg").shape==(264600,1),"Moloch heartbeat duration")

    def check_treasury():
        biome = check_realm("sunken_treasury", "treasury_bricks", "treasury_islands", "treasury_vaults",
                "gilded_crystal_cluster", "gilded_crystals", "sealed_vault_tower", "gilded_sanctum", "vault_seal",
                {"minecraft:gold_ingot","minecraft:emerald","sincrown:greed_coin"}, "treasury_portal",
                (("block/treasury_portal",16),("item/vault_seal",32),("item/treasury_key",32)), "treasury_ambient", "treasury_sky")
        env = assets/"textures/environment"
        for name, clamp in (("treasury_sky", False), ("treasury_balance", True)):
            meta = parsed[env/f"{name}.png.mcmeta"]["texture"]
            require(meta.get("blur") is True and meta.get("clamp") is clamp, f"{name}: incorrect sky filtering")
        with Image.open(env/"treasury_balance.png") as atlas:
            require(atlas.mode == "RGBA" and atlas.size == (2048, 2048), "Treasury balance atlas format")
            alpha = np.asarray(atlas.getchannel("A"))
            require(not alpha[:1920, [0, -1]].any() and not alpha[[0, 1919, 1920, -1]].any(),
                    "Treasury balance: visible edge or light sprite bleed")
            require(alpha[1984, 64] and not alpha[1920:, 128:].any(), "Treasury balance: misplaced spark")
            # The pillar must continue through row 1552 (east at eye level), not float above it.
            require(np.all(alpha[1530:1600, 900:1148] > 240) and alpha[220, 1024] > 240,
                    "Treasury balance: missing foundation or spire")
        for name,price in (("vault_seal",120),("taxman_ledger",36),("warden_ingot",40)):
            require("sincrown:"+name in parsed[data/"tags/item/greed"/f"value_{price}.json"]["values"], "valuation "+name)
            if price!=120:
                with Image.open(assets/"textures/item"/(name+".png")) as im: require(im.size==(16,16),name)
        require("AutoGlowingGeoLayer" in source("client/NativeRenderer"), "emissive renderer")
        spawns={s["type"] for s in biome["spawners"]["monster"] if s["weight"]>0}
        for mob,drop,attack,special in (("gilded_taxman","taxman_ledger","tax_cast","hook_swipe"),
                                        ("vault_warden","warden_ingot","vault_slam","shield_lock")):
            require("sincrown:"+mob in spawns and "sincrown:"+drop in strings(parsed[data/"loot_table/entities"/(mob+".json")]), mob)
            for suffix in (".png","_glowmask.png"):
                with Image.open(assets/"textures/entity"/(mob+suffix)) as im: require(im.size==(64,64) and im.getbbox(),mob)
            clips = parsed[assets/"animations"/(mob+".animation.json")]["animations"]
            for name in ("idle","walk",attack,special): require(f"animation.{mob}.{name}" in clips, "missing "+name)
        for cue in ("resonance_envy_greed treasury_ambient gilded_taxman_idle gilded_taxman_cast gilded_taxman_hurt "
                    "gilded_taxman_death vault_warden_idle vault_warden_slam vault_warden_lock vault_warden_hurt vault_warden_death").split():
            require(cue in events, "missing cue "+cue)

    def check_sanctum():
        from art_pipeline.sanctum import check_motion
        boss = "faceless_mimic"
        require("sincrown:"+boss in parsed[resources/"data/c/tags/entity_type/bosses.json"]["values"], "missing boss tag")
        for mob, size, actions in ((boss, 128, ("idle","walk","slash_combo","mirror_retreat","collapse_charge","staggered")),
                                    ("envy_mirror", 64, ("idle","pulse"))):
            geo = parsed[assets/"geo"/f"{mob}.geo.json"]["minecraft:geometry"][0]
            with Image.open(assets/"textures/entity"/f"{mob}_glowmask.png") as mask:
                require(mask.size==(size,size) and mask.getbbox(), "invalid mask: "+mob)
            require("entity.sincrown."+mob in en, "missing name: "+mob)
            clips = parsed[assets/"animations"/f"{mob}.animation.json"]["animations"]
            for action in actions:
                require(f"animation.{mob}.{action}" in clips, "missing clip: "+action)
            if mob == boss:
                bones = {bone["name"] for bone in geo["bones"]}
                require(18<=len(bones)<=22 and 6<=sum(b.startswith("shard_") for b in bones)<=8
                        and sum(b.startswith("hem_") for b in bones)==4, "incomplete boss rig")
                require(clips["animation.faceless_mimic.collapse_charge"]["animation_length"]==3.5,
                        "collapse animation must match 70 ticks")
                check_motion(geo, clips)
        for name in ("summon","slash","mirror_retreat","collapse_charge","collapse_boom","stagger","death"):
            key = "boss_"+name
            require(key in events and "subtitles.sincrown."+key in en, "missing boss cue: "+key)
            need(assets/"sounds"/(key+".ogg"), key)
        require(check_ogg(assets/"sounds/boss_collapse_charge.ogg").shape==(154350,1), "charge must last 3.5 s")

    def check_treasury_boss():
        from art_pipeline.treasury_boss import check_motion
        boss = "gilded_sovereign"
        require("sincrown:"+boss in parsed[resources/"data/c/tags/entity_type/bosses.json"]["values"], "missing Mammon boss tag")
        require("registerEntityRenderer(TreasuryMob.SOVEREIGN.get(), NativeRenderer::new)" in source("client/SinCrownClient")
                and "AutoGlowingGeoLayer" in source("client/NativeRenderer"), "missing Mammon glow renderer")
        geo = parsed[assets/"geo"/(boss+".geo.json")]["minecraft:geometry"][0]
        for suffix in (".png","_glowmask.png"):
            with Image.open(assets/"textures/entity"/(boss+suffix)) as image:
                require(image.size==(128,128) and image.getbbox(), "invalid Mammon texture "+suffix)
        bones = {bone["name"] for bone in geo["bones"] if bone.get("cubes")}
        required = set("root thorax crown_head chest_door_left chest_door_right gold_heart back_lock maul_arm "
                       "sovereign_maul shield_arm vault_buckler scale_halo leg_left leg_right".split())
        required.update(f"coin_{i}" for i in range(6))
        required.update(f"robe_hem_{i}" for i in range(4))
        require(18<=len(geo["bones"])<=24 and required<=bones, f"Mammon rig: missing {required-bones}")
        clips = parsed[assets/"animations"/(boss+".animation.json")]["animations"]
        actions = "idle walk maul_combo seize_guard heart_open snap_shut bait_stagger counter_sweep staggered".split()
        require(set(clips)=={"animation."+boss+"."+a for a in actions}, "incorrect Mammon animation set")
        heart = clips["animation.gilded_sovereign.heart_open"]
        require(heart["animation_length"]==6 and {"chest_door_left","chest_door_right","gold_heart"}<=heart["bones"].keys(),
                "heart animation must open both doors and last 120 ticks")
        check_motion(geo, clips)
        for name in "summon seize lock_break heart_open snap_shut counter stagger death".split():
            cue = "greed_boss_"+name
            require(cue in events and "subtitles.sincrown."+cue in en, "missing cue "+cue)
            need(assets/"sounds"/(cue+".ogg"),cue)
        require(check_ogg(assets/"sounds/greed_boss_heart_open.ogg").shape==(264600,1), "heart must last 6 s")

    def check_seed():
        name = 'sin_seed_rupture'
        for suffix in ('', '_glowmask'):
            with Image.open(assets/f'textures/entity/{name}{suffix}.png') as image:
                require(image.size == (64, 64) and image.getbbox(), 'invalid seed texture')
        clips = parsed[assets/f'animations/{name}.animation.json']['animations']
        for action, ticks in (('rupture', 28), ('prime_rupture', 36)):
            clip = clips[f'animation.{name}.{action}']
            require(not clip['loop'] and clip['animation_length']*20 == ticks, 'seed wind-up mismatch')
            require('core' in clip['bones'] and sum(b.startswith('claw_') for b in clip['bones']) == 4, 'seed shell')
        for cue in ('sin_seed_crack', 'sin_seed_birth', 'sin_seed_prime'):
            require(cue in events and check_ogg(assets/f'sounds/{cue}.ogg').shape[1] == 1, cue)
        for lang in (zh, en):
            require('%s' in lang['message.sincrown.sin_seed_prime'] and lang['entity.sincrown.sin_seed_rupture'], 'seed text')

    project = (code_root/"registry/GuideBook.java").exists() or (assets/"patchouli_books").exists()
    if project:
        errors.extend(sfx_coverage.audit(events, assets / "sounds"))
        check("registry", check_registry)
        check("Sin Seed", check_seed)
        check("opening resources", check_opening)
        check("skill trees", check_skills)
        check("modpack tags", check_modpack_tags)
        check("advancements", check_advancements)
        check("survival", check_survival)
        check("Envy assets", check_envy)
        check("Greed assets", check_greed)
        check("Gluttony assets", check_gluttony)
        check("Sloth assets", check_sloth)
        check("Pride assets", check_pride)
        check("Lust assets", check_lust)
        check("Wrath assets", check_wrath)
        check("Mirror Rift",check_rift)
        check("Sunken Treasury",check_treasury)
        check("Cinder Fissure",check_fissure)
        check("Rot Banquet",check_banquet)
        check("Slumber Realm", check_slumber)
        check("Crimson Garden", check_garden)
        check("Inverted Firmament", check_firmament)
        check("Asmodeus and theater devices", check_asmodeus)
        check("Asmodeus motion", check_asmodeus_motion, assets)
        check("Lucifer and court devices", check_lucifer)
        check("Lucifer motion", check_lucifer_motion, assets)
        check("Slumber assets", check_slumber_art)
        check("Belphegor", check_belphegor)
        check("Belphegor motion", check_belphegor_motion, assets)
        check("Belphegor sounds", check_belphegor_sounds)
        check("Star Eater Beelzebub",check_beelzebub)
        check("Blood Furnace Behemoth",check_behemoth)
        check("Sanctum",check_sanctum)
        check("Gilded Sovereign",check_treasury_boss)

    source_tree = java.parents[1] if java.parent.name == "main" and java.parents[1].name == "src" else java
    java_files = sorted(source_tree.rglob("*.java"))
    for file in java_files:
        code = file.read_text(encoding="utf-8")
        client = re.search(r"(?m)^\s*package\s+com\.sincrown\.client(?:\.\w+)*\s*;", code)
        if not client and re.search(r"\bnet\s*\.\s*minecraft\s*\.\s*client\s*\.", code):
            errors.append(f"{file}: client import in common code")
        if not file.is_relative_to(java):
            # Test-only fixtures are generated under build/ by self_test, never shipped.
            continue
        if client:
            for ref in re.findall(r'\bart\("([a-z0-9_]+)"', code):
                texture("gui/" + ref, file)
            for options in re.findall(r'\bdraw\(g,\s*([^,\n]+),', code):
                for ref in re.findall(r'"([a-z0-9_]+)"', options):
                    texture("gui/" + ref, file)
            screen = {"LiveHud": f"live.{namespace}.", "GreedVaultScreen": f"vault.{namespace}.",
                      "LustHud": f"hud.{namespace}.lust_",
                      "SlothHud": f"hud.{namespace}.sloth_"}.get(file.stem, f"tree.{namespace}.")
            for prefix, call in ((f"altar.{namespace}.", "label"), (screen, "text")):
                for key in re.findall(r'\b'+call+r'\("([a-z0-9_]+)"\s*[,)]', code):
                    if prefix + key not in en:
                        errors.append(f"{file}: missing label {prefix}{key}")
        for ref in re.findall(r'"((?:[a-z0-9_.-]+:)?[a-z0-9_./-]+\.png)"', code):
            texture(ref, file)
        for ref in re.findall(r'"((?:[a-z0-9_.-]+:)?[a-z0-9_./-]+\.(?:geo|animation)\.json)"', code):
            if local(ref) is not None:
                need(assets / local(ref), file)
        if "DeferredRegister<SoundEvent>" in code:
            for key in re.findall(r'\bregister\(\s*"([a-z0-9_.-]+)"', code):
                if key not in events:
                    errors.append(f"{file}: unregistered sound {key}")
        for key in re.findall(r'\btranslatable\(\s*"([^"]+)"\s*[,)]', code):
            if namespace in key and (key not in en or key not in zh):
                errors.append(f"{file}: untranslated {key}")
    if errors:
        raise ValueError("\n".join(dict.fromkeys(errors)))
    summary = (f"{len(parsed)} JSON/mcmeta, {len(list(assets.rglob('*.png')))} PNG, {len(files)} Vorbis, "
               f"{len(en)} language keys, {len(java_files)} Java sources")
    if project:
        summary += (f", {len(blocks)} blocks, {len(items)} items, {len(mobs)} entities, "
                    f"{len(list(assets.rglob('*.geo.json')))} rigs, {len(list(data.rglob('*.nbt')))} structures, "
                    f"{len(recipes)} recipes, {len(catalog(data/'advancement'))} advancements; "
                    "7 realms; 7 bosses; broken_crown_tower -> sovereign_seal -> unclaimed_court -> lucifer")
    return summary


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--assets", type=Path, default=ASSETS)
    parser.add_argument("--java", type=Path, default=ROOT / "src/main/java")
    parser.add_argument("--jar", type=Path, nargs="+", action="extend",
                        help="compare the current release JAR (literal path or glob) with the resource tree")
    args = parser.parse_args()
    try:
        jar = release_jar(args.jar) if args.jar else None
        summary = verify(args.assets.resolve(), args.java.resolve())
        if jar:
            check_jar(jar, args.assets.resolve().parents[1])
            print("PASS JAR", jar)
        print("PASS", summary)
    except (ValueError, OSError, zipfile.BadZipFile) as error:
        raise SystemExit(f"Asset verification failed:\n{error}")
