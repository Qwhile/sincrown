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
from audio_pipeline import sfx_coverage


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
                                ("slot", 0, 4), ("cooldown", 0, 72000)):
            n = node.get(attr, 0) if attr in ("slot", "cooldown") else node[attr]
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
        if path.stem in ("envy", "greed", "wrath", "gluttony"):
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


def check_jar(jar, resources):
    with zipfile.ZipFile(jar) as archive:
        entries = set(archive.namelist())
        require(len(entries) == len(archive.namelist()) and archive.testzip() is None, "damaged or duplicate ZIP entries")
        meta = "META-INF/neoforge.mods.toml"
        require(meta in entries and b'${' not in archive.read(meta), "unexpanded mod metadata")
        packaged = {n for n in entries if n.startswith("assets/sincrown/") and n.endswith(".ogg")}
        expected = {p.relative_to(resources).as_posix() for p in (resources/"assets/sincrown").rglob("*.ogg")}
        require(packaged == expected, f"JAR sound inventory mismatch: {packaged ^ expected}")
        for file in resources.rglob("*"):
            name = file.relative_to(resources).as_posix()
            if file.is_file() and name != meta:
                require(name in entries and archive.read(name) == file.read_bytes(), f"missing or stale JAR resource: {name}")
        require({"com/sincrown/SinCrown.class", "com/sincrown/client/SinCrownClient.class"} <= entries,
                "missing entrypoints")
        require(not any(n.endswith(("Tests.class", ".py", ".java", ".log", "BookReview.class"))
                        or n.startswith(("tools/", "com/sincrown/test/")) for n in entries), "non-release content in JAR")
        for name in entries:
            if name.endswith(".class") and not name.startswith("com/sincrown/client/"):
                require(b"net/minecraft/client/" not in archive.read(name), f"client dependency in {name}")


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
        except (ValueError, TypeError, OSError, RuntimeError, KeyError, IndexError, AttributeError, EOFError,
                OverflowError, AssertionError) as exc:
            errors.append(f"{path}: {exc}")
            return None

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
        if event.endswith("_ambient_addition"):
            require(2 <= count <= 3, "expected two or three ambient variants")
        for index, entry in enumerate(value["sounds"], 1):
            item = {"name": entry} if isinstance(entry, str) else entry
            name = local(item["name"])
            require(name and item["name"].startswith(namespace+":") and item.get("type", "file") == "file",
                    f"expected a local Vorbis sample, got {item}")
            require(name == (event if count == 1 else f"{event}_{index}"), f"mismatched sample {name}")
            volume = item.get("volume", 1)
            require(type(volume) in (float, int) and 0 < volume <= 1 and type(item.get("stream", False)) is bool,
                    f"invalid volume or stream flag: {item}")
            if event.endswith("_ambient"):
                require(count == 1 and item.get("stream") is True, "ambient loop must use stream: true")
                require(.52 <= volume <= .58, "ambient loop volume outside 0.52–0.58")
            path = assets / "sounds" / f"{name}.ogg"
            require(path not in files, f"duplicate sample: {name}")
            files.add(path)

    durations = {"mirror_ambient": 32, "treasury_ambient": 34, "fissure_ambient": 32, "banquet_ambient": 32}

    def sound_check(path):
        # check_ogg applies the builder's decoded seam checks to every *_ambient.ogg.
        frames = check_ogg(path)
        if path.stem in durations:
            require(frames.shape == (durations[path.stem] * RATE, 2), "incorrect ambient duration or channels")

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
    recipes = catalog(data/"recipe")
    def check_registry():
        registration = "\n".join(source(f) for f in ("registry/ModBlocks", "registry/EnvyItems", "registry/GreedItems",
                                                    "registry/WrathItems", "registry/GluttonyItems", "rift/MirrorRift", "treasury/SunkenTreasury", "fissure/CinderFissure", "banquet/RotBanquet"))
        blocks.update(re.findall(r'BLOCKS\.register(?:SimpleBlock)?\(\s*"(\w+)"', registration))
        items.update(re.findall(r'ITEMS\.register(?:SimpleItem)?\(\s*"(\w+)"', registration))
        block_items = blocks - {"mirror_portal", "treasury_portal", "cinder_portal", "banquet_portal"}
        items.update(block_items)
        types = dict(re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("envy/MirrorMob") + source("treasury/TreasuryMob") + source("fissure/FissureMob") + source("banquet/BanquetMob")))
        types.update(re.findall(r'(\w+)\s*=\s*link\("(\w+)"', source("banquet/BanquetMob")))
        types.update(re.findall(r'(\w+)\s*=\s*TYPES\.register\(\s*"(\w+)"', source("seed/SinSeedRupture")))
        mobs.update(types.values())
        require(len(blocks) == 26 and len(items) == 66 and len(mobs) == 22, "registry coverage changed")
        require(set(catalog(assets/"blockstates")) == set(catalog(assets/"models/block")) == blocks,
                "blockstates or block models differ from registered blocks")
        require(set(catalog(assets/"models/item")) == items | {"apocalypse_book"},
                "item models differ from registered items and Patchouli cover")
        for block in sorted(blocks):
            require(f"block.sincrown.{block}" in en, f"untranslated block {block}")
            variants = parsed[assets/"blockstates"/(block+".json")]["variants"]
            axes = {"mirror_pillar": "xyz", "mirror_portal": "xz", "treasury_pillar":"xyz", "treasury_portal":"xz", "fissure_pillar":"xyz", "cinder_portal":"xz", "banquet_pillar":"xyz", "banquet_portal":"xz"}.get(block)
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
            if item.endswith("_spawn_egg"):
                require(obj["parent"] == "minecraft:item/template_spawn_egg" and item[:-10] in mobs,
                        f"{item}: unknown egg or model")
            else:
                require(obj["parent"] in ("minecraft:item/generated", "minecraft:item/handheld")
                        and obj["textures"]["layer0"] == "sincrown:item/"+item, f"{item}: wrong texture or parent")
        client = source("client/SinCrownClient")
        for field, mob in types.items():
            require(f"entity.sincrown.{mob}" in en, f"untranslated entity {mob}")
            owner = "TreasuryMob" if mob in ("gilded_taxman", "vault_warden", "gilded_sovereign") else "MirrorMob"
            if mob in ("blister_leech", "maw_stalker", "blood_furnace_behemoth", "boiling_vesicle", "flesh_pylon"):
                owner="FissureMob"
            if mob in ("honeycomb_grub", "maw_attendant", "star_eater_beelzebub", "star_morsel", "gastric_gland"): owner="BanquetMob"
            if mob == 'sin_seed_rupture': owner = 'SinSeedRupture'
            require(f"registerEntityRenderer({owner}.{field}.get()," in client, f"missing renderer {mob}")
            rig = "shadow_mirror" if mob == "hostile_echo" else mob
            need(assets/"geo"/(rig+".geo.json"), mob)
        require('return "shadow_mirror"' in source("envy/HostileEcho"), "echo rig changed")
        registered = re.findall(r'\bregister\(\s*"([\w.-]+)"', source("registry/ModSounds"))
        sounds = set(registered)
        require(len(registered) == len(sounds), "duplicate sound registration")
        require(sounds == set(events), f"sound registry mismatch: {sounds ^ set(events)}")
        for biome, loop, chance in (("mirror_rift", "mirror_ambient", .009),
                                    ("sunken_treasury", "treasury_ambient", .008),
                                    ("cinder_fissure", "fissure_ambient", .011), ("rot_banquet", "banquet_ambient", .008)):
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
        original = None
        for locale, lang in (("en_us", en), ("zh_cn", zh)):
            root = pack / locale
            categories = catalog(root/"categories")
            entries = catalog(root/"entries")
            used, layout = set(), {}
            require(set(categories) == {"origin", "overload", "rift", "sanctum", "treasury", "fissure", "banquet"} and len(entries) >= 17
                    and {"roadmap", "synergy_guide", "treasury_ritual","sovereign_duel","wrath","fissure_gate","fissure_hunt","wrath_echo","banquet_gate","banquet_hunt",
                         "gluttony","feast_ritual","beelzebub_duel","blood_ritual","behemoth_duel"} <= entries.keys()
                    and {local(e["category"]) for e in entries.values()} == set(categories),
                    f"{locale}: missing chapter, entry or category")
            require({name for name,entry in entries.items() if entry["category"]=="sincrown:banquet"}
                    >= {"gluttony","banquet_gate","banquet_hunt","feast_ritual","beelzebub_duel"},
                    f"{locale}: incomplete Rot Banquet chapter")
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
                    require(kind in {"patchouli:"+t for t in ("text", "crafting", "smithing", "multiblock",
                                                              "spotlight", "entity")}, f"unknown page {kind}")
                    if kind in ("patchouli:crafting", "patchouli:smithing"):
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
                            require(key in recipes and recipes[key]["type"].startswith(
                                "minecraft:"+kind.split(":")[1]+"_"), f"{entry}: wrong or missing recipe {page[tag]}")
                            used.add(key)
                    layout_page = {k:v for k,v in page.items() if k not in ("name", "title", "text")}
                    layout_page["references"] = sorted(re.findall(r"\$\(([lk]:[^)]+)\)", page.get("text","")))
                    chapter["pages"].append(layout_page)
            require(used == set(recipes), f"{locale}: missing recipes {set(recipes) - used}")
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
        require(set(milestones) == {"root", "awaken", "enter_rift", "three_cores", "shardblade", "mask",
                                    "faceless_mimic"} | set(branches), "missing or unknown milestone")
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
                    recipe = recipes[local(criterion["conditions"]["recipe_id"])]
                    require(recipe["result"]["id"] == ui["icon"]["id"], f"{key}: mismatched craft target")
                elif trigger == "minecraft:changed_dimension":
                    target = {"enter_rift":"mirror_rift", "enter_treasury":"sunken_treasury","enter_fissure":"cinder_fissure","enter_banquet":"rot_banquet"}[key]
                    require(criterion["conditions"]["to"] == "sincrown:"+target, "wrong destination")
                elif trigger == "minecraft:inventory_changed":
                    item, = criterion["conditions"]["items"]
                    require((key == "three_seals" and item["items"] == "sincrown:vault_seal" and item["count"] == {"min":3})
                             or (key == "three_feast_seals" and item["items"] == "sincrown:feast_seal" and item["count"] == {"min":3})
                             or (key == "three_blood_seals" and item["items"] == "sincrown:blood_seal" and item["count"] == {"min":3})
                             or (key == "three_cores" and item["items"] == "sincrown:shattered_mirror_core"
                             and item["count"] == {"min":3}) or (key == "root" and item["items"] == "patchouli:guide_book"
                             and item["components"] == {"patchouli:book":"sincrown:apocalypse_book"}), f"{key}: wrong item")
                else:
                    require(trigger == "minecraft:impossible" and name == "achieved"
                            and f'award(player, "{key}")' in source("registry/Milestones"), f"{key}: unhandled milestone")
        require("parent" not in milestones["root"] and "background" in milestones["root"]["display"],
                "invalid advancement root")

    def check_survival():
        drops = blocks - {"mirror_portal", "mirror_summon_altar", "treasury_portal", "treasury_summon_altar", "cinder_portal", "blood_summon_altar", "banquet_portal", "feast_summon_altar"}
        pickaxe = parsed[resources/"data/minecraft/tags/block/mineable/pickaxe.json"]["values"]
        for block in drops:
            loot = parsed[data/"loot_table/blocks"/(block+".json")]
            require("sincrown:"+block in pickaxe and "sincrown:"+block in strings(loot), f"{block}: no recovery")
        for name, table in catalog(data/"loot_table").items():
            for key in strings(table):
                if key.startswith("sincrown:"):
                    require(local(key) in items, f"{name}: unregistered loot {key}")
        shards = parsed[data/"tags/item/mirror_shards.json"]["values"]
        require(set(shards) == {"sincrown:hollow_mirror_shard", "sincrown:rift_shard"}, "missing shard alternative")
        require(recipes["apocalypse_book"]["result"]["components"]["patchouli:book"] == "sincrown:apocalypse_book",
                "guide binding missing")
        require(recipes["charge_shardblade"]["result"]["components"]["sincrown:mirror_energy"] == 100,
                "broken blade recharge")
        materials = {"bone", "honey_block", "honeycomb", "leather", "book", "charcoal", "cobbled_deepslate", "gold_ingot", "amethyst_shard",
                     "iron_ingot", "iron_axe", "iron_sword", "diamond_sword", "obsidian", "diamond", "gold_block",
                     "magma_block", "blaze_rod", "iron_block", "deepslate_bricks", "magma_cream"}
        accessible = {"minecraft:"+item for item in materials}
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
            else:
                require(spec["type"] == "minecraft:smithing_transform", f"{name}: unknown crafting station")
                parts = [spec[key] for key in ("template", "base", "addition")]
            inputs[name] = [[p["item"]] if "item" in p else
                            parsed[data/"tags/item"/(local(p["tag"])+".json")]["values"] for p in parts]
            result = spec["result"]["id"]
            require(local(result) in items or result == "patchouli:guide_book", f"{name}: bad craft output")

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
                 "sincrown:cinder_frame", "sincrown:fissure_key", "sincrown:banquet_frame", "sincrown:banquet_key"} <= accessible, "circular opening progression")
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
        for table in ("entities/hollow_stalker", "entities/mirror_sentinel", "chests/mirror_watchtower",
                      "entities/gilded_taxman", "entities/vault_warden", "chests/sealed_vault_tower",
                      "entities/honeycomb_grub", "entities/maw_attendant", "chests/banquet_cellar",
                      "entities/blister_leech", "entities/maw_stalker", "chests/slag_bastion"):
            accessible.update(s for s in strings(parsed[data/"loot_table"/(table+".json")]) if s.startswith("sincrown:"))
        pending = reachable()
        require(pending == {"charge_shardblade", "charge_reaper"}, f"unreachable pre-boss recipes: {pending}")
        accessible.update(("sincrown:greed_core", "sincrown:mark_of_greed"))
        accessible.update(("sincrown:envy_core", "sincrown:mark_of_envy", "sincrown:rift_shard",
                           "sincrown:fractured_emerald_crystal"))
        require(not reachable(), "unreachable post-boss recipes")
        required = {"sincrown:"+i for i in items if not i.endswith("_spawn_egg") and i not in ("mirror_summon_altar", "treasury_summon_altar", "blood_summon_altar", "feast_summon_altar")}
        require("WrathItems.MARK, WrathItems.CORE" in source("fissure/BloodFurnaceBehemoth")
                and "sincrown:blood_seal" in accessible, "missing Moloch offering or personal loot")
        accessible.update(("sincrown:mark_of_wrath","sincrown:wrath_core"))
        require("GluttonyItems.MARK.get()" in source("command/SinCommands"), "missing debug mark reward")
        require("GluttonyItems.MARK, GluttonyItems.CORE" in source("banquet/StarEaterBeelzebub")
                and "sincrown:feast_seal" in accessible, "missing Beelzebub offering or personal loot")
        accessible.add("sincrown:mark_of_gluttony")
        require(required <= accessible, f"unobtainable items: {required-accessible}")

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
        require(sum(k.startswith("gluttony_") for k in events)==9,"Gluttony sounds")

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
                {1: (keys[2],160), 2: (keys[5],200), 3: (keys[8],240), 4: (keys[11],1200)}, "Greed active slots")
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
        with Image.open(assets/f"textures/environment/{sky_name}.png") as im:
            sky = np.asarray(im)
            require(im.size==(1024,512) and np.array_equal(sky[:,0],sky[:,-1]) and
                    np.all(sky[256]==list(biome["effects"]["fog_color"].to_bytes(3,"big"))), "sky seam or horizon")
        for name in (towers, altar):
            need(data/"structure"/(name+".nbt"), name)
            start = parsed[world/"structure"/(name+".json")]
            spread = parsed[world/"structure_set"/(name+".json")]
            element = parsed[world/"template_pool"/(name+".json")]["elements"][0]["element"]
            require("sincrown:"+name == start["start_pool"] == element["location"] == spread["structures"][0]["structure"]
                    and element["projection"]=="rigid" and start["biomes"]==key and start["size"]>0, "jigsaw: "+name)
            if name == towers:
                zone = spread["placement"]["exclusion_zone"]
                require(zone["other_set"]==f"sincrown:{altar}" and zone["chunk_count"]>0,"tower exclusion")
        table = parsed[data/f"loot_table/chests/{towers}.json"]
        require(not table.get("functions") and table["pools"][0]=={"rolls":1,"entries":[{"type":"minecraft:item","name":f"sincrown:{seal}"}]}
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
                if width==16: require(np.all((frames[...,3]>0)&(frames[...,3]<255)), "portal alpha")
        return biome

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
        errors.extend(sfx_coverage.audit(events, assets / "sounds", ROOT / "tools/audio_pipeline/sfx_builder.py"))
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
        check("Wrath assets", check_wrath)
        check("Mirror Rift",check_rift)
        check("Sunken Treasury",check_treasury)
        check("Cinder Fissure",check_fissure)
        check("Rot Banquet",check_banquet)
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
            screen = "live" if file.stem == "LiveHud" else "vault" if file.stem == "GreedVaultScreen" else "tree"
            for prefix, call in (("altar", "label"), (screen, "text")):
                for key in re.findall(r'\b'+call+r'\("([a-z0-9_]+)"\s*[,)]', code):
                    if f"{prefix}.{namespace}.{key}" not in en:
                        errors.append(f"{file}: missing {prefix} label {key}")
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
                    f"{len(recipes)} recipes, {len(catalog(data/'advancement'))} advancements")
    return summary


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--assets", type=Path, default=ASSETS)
    parser.add_argument("--java", type=Path, default=ROOT / "src/main/java")
    parser.add_argument("--jar", type=Path, help="also compare the distribution JAR with the resource tree")
    args = parser.parse_args()
    try:
        print("PASS", verify(args.assets.resolve(), args.java.resolve()))
        if args.jar:
            jars = sorted(args.jar.parent.glob(args.jar.name)) if "*" in args.jar.name else [args.jar]
            require(len(jars) == 1, f"expected one release JAR, found {jars}")
            check_jar(jars[0], args.assets.resolve().parents[1])
            print("PASS JAR", jars[0])
    except (ValueError, OSError, zipfile.BadZipFile) as error:
        raise SystemExit(f"Asset verification failed:\n{error}")
