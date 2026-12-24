"""Declarative Bedrock geometry, non-rotating Box UV packing and material baking."""
from dataclasses import dataclass
from math import isfinite
from pathlib import Path
import random
import re

from PIL import Image, ImageColor

from .common import save_png, write_json

MATERIALS = {
    "nectar": ("#51250C","#A2410E","#E88530","#FFAF39","#FFDE99","#FFF0B5"),
    "chitin": ("#130E17","#1A110B","#39202A","#51250C","#93421D","#CC833A"),
    "coke": ("#09070C","#180F19","#31232C","#57434A","#896969","#B89588"),
    "sinew": ("#1C0B19","#46101E","#771823","#B42B2D","#E95D4D","#FFC7B2"),
    "bone": ("#4B282B","#8D5950","#CF9380","#ECBFA1","#FFF2CC","#FFFFE5"),
    "boil": ("#410820","#82101D","#CB2022","#EC4026","#FF8D4B","#FFF2CC"),
    "ember": ("#9B1421","#E34238","#FF6732","#FFAC56","#FFE593","#FFF6DA"),
    "obsidian": ("#0A0D10", "#14232F", "#1A2932", "#31404A", "#44525B", "#899CA6"),
    "emerald": ("#061D21", "#073C38", "#0F5C42", "#149A72", "#2AD69F", "#B8FFF0"),
    "cloth": ("#090B13", "#16172B", "#242740", "#323D54", "#46556B", "#636C81"),
    "mirror": ("#121A26", "#28384A", "#44525B", "#8098A2", "#B6D9DB", "#E7FFFC"),
    "antique": ("#1F1518", "#452927", "#74503A", "#AD7641", "#E0AC63", "#FFE5A1"),
    "amethyst": ("#130E22", "#27153D", "#412259", "#5A2C82", "#9653BB", "#D5A9FF"),
    "lacquer": ("#06080F", "#090D15", "#0E1622", "#172233", "#29394A", "#51657A"),
    "jadeglass": ("#06181D", "#082832", "#0B453C", "#0F5C42", "#149A72", "#2AD69F"),
    "rime": ("#0F5C42", "#128865", "#22AC84", "#2AD69F", "#76F9C9", "#B8FFF0"),
    "blackgold": ("#0E0B0A", "#191117", "#30202A", "#433038", "#58400A", "#B57522"),
    "brass": ("#30202A", "#58400A", "#B57522", "#EDBF38", "#FFE17C", "#FFF6B0"),
    "sunfire": ("#58400A", "#B57522", "#EDBF38", "#FFDF74", "#FFF6B0", "#FFF6B0"),
    "wax": ("#0E0B0A", "#30202A", "#711B26", "#9B1D2C", "#D23932", "#FF6A5A"),
    "ruby": ("#30202A", "#9B1D2C", "#C73437", "#FF6A5A", "#FF9781", "#FFF6B0"),
}
LIGHT = {"up": 1, "north": 0, "east": 0, "south": -1, "west": -1, "down": -2}


def box_faces(size, uv):
    """Return six (left, top, width, height) regions, in texture pixel units."""
    w, h, d = size
    u, v = uv
    return {"east": (u, v+d, d, h), "north": (u+d, v+d, w, h),
            "west": (u+d+w, v+d, d, h), "south": (u+2*d+w, v+d, w, h),
            "up": (u+d, v, w, d), "down": (u+d+w, v, w, d)}


def pack_uv(sizes, width, height):
    """MaxRects short-side fit. Split every intersecting free region, then discard subsets."""
    boxes = [(2*(w+d), h+d) for w, h, d in sizes]
    free = [(0, 0, width, height)]
    result = [None] * len(boxes)
    for i in sorted(range(len(boxes)), key=lambda j: (-max(boxes[j]), -boxes[j][0]*boxes[j][1])):
        w, h = boxes[i]
        fits = [(min(r-l-w, b-t-h), (r-l)*(b-t), t, l) for l, t, r, b in free if r-l >= w and b-t >= h]
        if not fits:
            raise ValueError(f"Box UV atlas {width}x{height} exhausted at cube {i} ({w}x{h})")
        _, _, y, x = min(fits)
        result[i] = (x, y)
        regions = set()
        for l, t, r, b in free:
            if l >= x+w or r <= x or t >= y+h or b <= y:
                regions.add((l, t, r, b))
                continue
            if l < x:
                regions.add((l, t, x, b))
            if r > x+w:
                regions.add((x+w, t, r, b))
            if t < y:
                regions.add((l, t, r, y))
            if b > y+h:
                regions.add((l, y+h, r, b))
        free = [(l, t, r, b) for l, t, r, b in regions if not any(
            a <= l and c <= t and e >= r and f >= b and (l, t, r, b) != (a, c, e, f)
            for a, c, e, f in regions)]
    return result


def _vector(value):
    if len(value) != 3 or not all(isfinite(n) for n in value):
        raise ValueError(f"invalid vector: {value}")
    return tuple(value)


@dataclass(frozen=True)
class Cube:
    bone: str
    center: tuple
    size: tuple
    material: str
    rotation: tuple
    pivot: tuple

    def geometry(self, uv):
        value = {"origin": [c - s/2 for c, s in zip(self.center, self.size)], "size": self.size, "uv": uv}
        if any(self.rotation):
            value.update(rotation=self.rotation, pivot=self.pivot)
        return value


def _paint(atlas, glow, material, side, region, rng):
    colors = [ImageColor.getrgb(color) for color in MATERIALS[material]]
    u, v, w, h = region
    for y in range(h):
        for x in range(w):
            left, top = x == 0, y == 0
            edge = left or top or x == w-1 or y == h-1
            shade = 3 + LIGHT[side] + rng.choice((0, 0, 0, -1))
            if material in ("emerald", "jadeglass", "rime"):
                shade += (x * h + y * w < w * h) + ((2*x+y) % 5 == 0)
            elif material == "mirror":
                shade += (2 if (x+y) % 7 in (1, 2) else 0) - (x == w//2 + y//3)
            elif material in ("cloth", "wax"):
                shade += (0, -1, -1, 0, 1)[x % 5] - (y > .6*h)
            else:
                shade -= 1
            if edge:
                shade += 1 if top or left else -2
                if rng.random() < .12 and material != "cloth":
                    shade += 1  # worn bevel
            index = max(0, min(5, shade))
            if material == "boil":
                vein = (x + (y//2) + (y%3==0)) % 5 == 1 or (2*x-y)%9 == 0
                index = (5 if left or top or (x+y)%3 else 4) if vein else min(3, index+1)
            atlas.putpixel((u+x, v+y), colors[index])
            if (material in ("emerald", "amethyst", "boil") and index >= 4) or material in ("rime", "sunfire", "ruby","ember","nectar"):
                glow.putpixel((u+x, v+y), colors[index])


class GeoBuilder:
    def __init__(self, name, resolution=64, *, model_space=False, compact=False):
        if not re.fullmatch("[a-z0-9_]+", name) or resolution not in (64, 128):
            raise ValueError("use a resource id and 64 or 128 texels")
        self.name, self.resolution = name, resolution
        self.model_space = model_space
        self.compact = compact
        self.bones, self.cubes = {}, []

    def angles(self, xyz):
        # GeckoLib mirrors the X coordinate and negates pitch and yaw on load.
        # In the source (pre-mirror) basis, pitch and roll must therefore flip.
        x,y,z = xyz
        return (-x,y,-z) if self.model_space else xyz

    def bone(self, name, pivot, parent=None, rotation=(0, 0, 0)):
        if name in self.bones or not name or (parent is not None and parent not in self.bones):
            raise ValueError(f"duplicate bone or unresolved parent: {name}/{parent}")
        bone = {"name": name, "pivot": _vector(pivot)}
        if parent is not None:
            bone["parent"] = parent
        if any(rotation):
            bone["rotation"] = self.angles(_vector(rotation))
        self.bones[name] = bone
        return self

    def cube(self, bone, center, size, material, rotation=(0, 0, 0), pivot=None):
        if bone not in self.bones or material not in MATERIALS:
            raise ValueError(f"unknown bone or material: {bone}/{material}")
        if not all(isinstance(x, int) and x > 0 for x in _vector(size)):
            raise ValueError("Box UV dimensions must be positive integers")
        self.cubes.append(Cube(bone, _vector(center), tuple(size), material,
                               self.angles(_vector(rotation)), _vector(center if pivot is None else pivot)))
        return self

    def export(self, assets: Path, seed=73, compact=False, shell_limit=2):
        if not self.cubes:
            raise ValueError("empty model")
        n = self.resolution
        atlas = Image.new("RGBA", (n, n))
        glow = Image.new("RGBA", atlas.size)
        bones = {k: dict(v) for k, v in self.bones.items()}
        # Bedrock inflate restores the exact exterior, centred on the same pivot.
        # Spend fewer atlas texels on deep, broad volumes, never on thin trim.
        shells = [min(shell_limit, min(c.size)-1) if (compact or self.compact) and max(c.size)>=4 else 0 for c in self.cubes]
        sizes = [tuple(d-k for d in c.size) for c,k in zip(self.cubes,shells)]
        offsets = pack_uv(sizes, n, n)
        rng = random.Random(seed)
        for cube, uv, size, shell in zip(self.cubes, offsets, sizes, shells):
            geo_cube = cube.geometry(uv)
            if shell:
                geo_cube.update(inflate=shell/2, size=size, origin=[x+shell/2 for x in geo_cube["origin"]])
            bones[cube.bone].setdefault("cubes", []).append(geo_cube)
            for side, rect in box_faces(size, uv).items():
                _paint(atlas, glow, cube.material, side, rect, rng)
        span = max(abs(c.center[i]) + c.size[i]/2 for c in self.cubes for i in (0, 2))
        bottom = min(c.center[1] - c.size[1]/2 for c in self.cubes)
        top = max(c.center[1] + c.size[1]/2 for c in self.cubes)
        desc = {"identifier": f"geometry.sincrown.{self.name}", "texture_width": n, "texture_height": n,
                "visible_bounds_width": 1 + span/8, "visible_bounds_height": 1 + (top-bottom)/16,
                "visible_bounds_offset": [0, (top+bottom)/32, 0]}
        geo = assets / "geo" / f"{self.name}.geo.json"
        texture = assets / "textures/entity" / f"{self.name}.png"
        mask = texture.with_name(self.name + "_glowmask.png")
        write_json(geo, {"format_version": "1.12.0", "minecraft:geometry": [
            {"description": desc, "bones": list(bones.values())}]})
        save_png(atlas, texture)
        save_png(glow, mask)
        return geo, texture, mask
