"""Orthographic, pixel-exact Box UV renderer with a per-pixel depth buffer."""
import argparse
import sys
from math import cos, sin, radians
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from art_pipeline.common import PREVIEWS, read_json, save_png
from art_pipeline.geo_builder import box_faces

# Top-left corner and texture U/V directions in a unit cube, before the Bedrock X flip.
FACES = {
    "north": ((0, 1, 0), (1, 0, 0), (0, -1, 0)),
    "south": ((1, 1, 1), (-1, 0, 0), (0, -1, 0)),
    "east": ((0, 1, 1), (0, 0, -1), (0, -1, 0)),
    "west": ((1, 1, 0), (0, 0, 1), (0, -1, 0)),
    "up": ((0, 1, 1), (1, 0, 0), (0, 0, -1)),
    "down": ((0, 0, 0), (1, 0, 0), (0, 0, 1)),
}
VIEWS = (("FRONT", 0, 0), ("SIDE", 90, 0), ("BACK", 180, 0), ("ISO 45", 45, 35.26439))


def sample(keys, t, fallback):
    if keys is None:
        return np.array(fallback)
    if isinstance(keys, list):
        return np.array(keys)
    frames = sorted((float(k), v) for k, v in keys.items())
    times, values = zip(*frames)
    return np.array([np.interp(t, times, column) for column in zip(*values)])


def transform(bone, channels, time):
    pivot = np.array(bone.get("pivot", (0, 0, 0)))
    position = sample(channels.get("position"), time, (0, 0, 0))
    scale = sample(channels.get("scale"), time, (1, 1, 1))
    rotation = sample(channels.get("rotation"), time, (0, 0, 0)) + bone.get("rotation", (0, 0, 0))
    x, y, z = np.radians(rotation)*[-1,1,-1]
    rx = [[1, 0, 0], [0, cos(x), -sin(x)], [0, sin(x), cos(x)]]
    ry = [[cos(y), 0, sin(y)], [0, 1, 0], [-sin(y), 0, cos(y)]]
    rz = [[cos(z), -sin(z), 0], [sin(z), cos(z), 0], [0, 0, 1]]
    matrix = np.eye(4)
    matrix[:3, :3] = np.asarray(rz) @ ry @ rx @ np.diag(scale)
    matrix[:3, 3] = pivot + position - matrix[:3, :3] @ pivot
    return matrix


def scene(geometry, animation, time):
    bones = {b["name"]: b for b in geometry["bones"]}
    poses = {}
    if animation:
        length = animation["animation_length"]
        time = time % length if animation.get("loop") else min(length, time)

    def pose(name, stack=()):
        if name in stack:
            raise ValueError(f"cyclic bone hierarchy: {stack}")
        if name not in poses:
            bone = bones[name]
            parent = pose(bone["parent"], (*stack, name)) if "parent" in bone else np.eye(4)
            poses[name] = parent @ transform(bone, animation.get("bones", {}).get(name, {}), time)
        return poses[name]

    for name, bone in bones.items():
        for cube in bone.get("cubes", ()):
            tx = pose(name) @ transform(cube, {}, time)
            pad = cube.get("inflate",0)
            size = np.asarray(cube["size"])+2*pad
            regions = box_faces(cube["size"], cube["uv"])
            for face, (corner, u, v) in FACES.items():
                p = np.array(corner)
                quad = np.array([p, p+u, p+v, p+u+v]) * size + cube["origin"] - pad
                yield quad @ tx[:3, :3].T + tx[:3, 3], regions[face]


def camera(yaw, elevation):
    a, b = radians(yaw), radians(elevation)
    return np.array([[cos(a), 0, sin(a)], [-sin(a)*sin(b), cos(b), cos(a)*sin(b)],
                     [sin(a)*cos(b), sin(b), -cos(a)*cos(b)]])


def raster(quad, uv, texture, mask, depth, pixels, light):
    origin, right, down, _ = quad
    matrix = np.column_stack([right-origin, down-origin])
    if np.linalg.det(matrix[:2]) < 1e-7:
        return
    x0, y0 = np.maximum(0, np.floor(quad[:, :2].min(axis=0)).astype(int))
    x1, y1 = np.minimum(depth.shape[::-1], np.ceil(quad[:, :2].max(axis=0)).astype(int))
    if x0 >= x1 or y0 >= y1:
        return
    y, x = np.mgrid[y0:y1, x0:x1].reshape((2, -1))
    a, b = np.linalg.inv(matrix[:2]) @ [x+.5-origin[0], y+.5-origin[1]]
    z = origin[2] + a * matrix[2, 0] + b * matrix[2, 1]
    inside = (a >= 0) & (b >= 0) & (a < 1) & (b < 1) & (z > depth[y, x])
    u, v, w, h = uv
    tx, ty = u + (w*a[inside]).astype(int), v + (h*b[inside]).astype(int)
    visible = texture[ty, tx, 3] > 0
    x, y = x[inside][visible], y[inside][visible]
    depth[y, x] = z[inside][visible]
    pixels[y, x] = texture[ty, tx][visible]
    light[y, x] = mask[ty, tx][visible]


def render(geo, texture, mask, output, animation=None, clip=None, time=0, cell=344):
    geometry = read_json(geo)["minecraft:geometry"][0]
    desc = geometry["description"]
    base = np.asarray(Image.open(texture).convert("RGBA"))
    glow = np.asarray(Image.open(mask).convert("RGBA"))
    if base.shape != glow.shape or base.shape[:2] != (desc["texture_height"], desc["texture_width"]):
        raise ValueError("atlas or glowmask size does not match geometry")
    motion = {}
    if animation:
        animations = read_json(animation)["animations"]
        motion = animations[clip or next(iter(animations))]
    faces = list(scene(geometry, motion, time))
    cameras = [camera(yaw, elevation) for _, yaw, elevation in VIEWS]
    points = np.concatenate([quad for quad, _ in faces])
    views = [(points @ cam.T)[:, :2] for cam in cameras]
    scale = (cell - 72) / max(np.ptp(view, axis=0).max() for view in views)
    preview = Image.new("RGB", (2*cell+3, 2*cell+3), "#44525B")
    for i, ((name, _, _), cam, view) in enumerate(zip(VIEWS, cameras, views)):
        center = (view.min(axis=0) + view.max(axis=0)) / 2
        depth = np.full((cell, cell), -np.inf)
        pixels = np.zeros((cell, cell, 4), dtype=np.uint8)
        light = np.zeros_like(pixels)
        for quad, uv in faces:
            projected = quad @ cam.T
            projected[:, :2] = (projected[:, :2]-center) * [scale, -scale] + [cell/2, cell/2+9]
            raster(projected, uv, base, glow, depth, pixels, light)
        layer = Image.fromarray(pixels)
        emissive = Image.fromarray(light)
        panel = Image.new("RGBA", (cell, cell), "#111920")
        draw = ImageDraw.Draw(panel)
        for k in range(0, cell, 24):
            draw.line((0, k, cell, k), "#17232B")
            draw.line((k, 0, k, cell), "#17232B")
        draw.text((14, 10), f"0{i+1}   /   {name}", "#B8FFF0", ImageFont.load_default(14))
        draw.text((cell-16, 10), f"{time:.2f} s", "#7D9B9D", ImageFont.load_default(13), anchor="ra")
        halo = emissive.filter(ImageFilter.GaussianBlur(6))
        panel.alpha_composite(halo)
        panel.alpha_composite(layer)
        panel.alpha_composite(emissive)
        preview.paste(panel, (i%2*(cell+3), i//2*(cell+3)))
    save_png(preview, output)
    return preview


def block_sheet(assets, names, output):
    """Rasterize the actual axis-aligned Java block JSON, including UV crops and face shade."""
    board = Image.new("RGB", (640, len(names)*294), "#111920")
    for row, name in enumerate(names):
        model = read_json(assets / "models/block" / (name + ".json"))
        tiles = {k: np.asarray(Image.open(assets/"textures"/(v.split(":")[1]+".png")).convert("RGBA"))
                 for k, v in model["textures"].items()}
        for col, (yaw, tilt) in enumerate(((0, 0), (42, 28))):
            cam = camera(yaw, tilt)
            depth = np.full((266, 320), -np.inf)
            pixels = np.zeros((266, 320, 4), dtype=np.uint8)
            mask = np.zeros_like(pixels)
            for element in model["elements"]:
                start = np.array(element["from"])
                span = np.array(element["to"]) - start
                for face, data in element["faces"].items():
                    corner, u, v = FACES[face]
                    p = np.array(corner)
                    quad = np.array([p, p+u, p+v, p+u+v])*span + start - 8
                    projection = quad @ cam.T
                    projection[:, :2] = projection[:, :2]*[10, -10] + [160, 124]
                    x, y, x1, y1 = data["uv"]
                    tex = tiles[data["texture"][1:]].copy()
                    tex[:, :, :3] = tex[:, :, :3] * {"north": .91, "east": .68}.get(face, 1)
                    raster(projection, (x, y, x1-x, y1-y), tex, np.zeros_like(tex), depth, pixels, mask)
            layer = Image.fromarray(pixels)
            board.paste(layer, (320*col, row*294), layer)
            ImageDraw.Draw(board).text((320*col+160, row*294+260), name, "#B8FFF0", ImageFont.load_default(14), anchor="ma")
    save_png(board, output)


def floor_plans(cells, radius, layers, colors, output):
    """Top visible material within each cut, rendered directly from the saved NBT."""
    step = 300//(2*radius+1)
    height = ((len(layers)+2)//3)*340+40
    treasury = "sincrown:treasury_bricks" in colors
    label = "#ffc7b2" if "sincrown:fissure_bricks" in colors else "#fff6b0" if treasury else "#b8fff0"
    board = Image.new("RGB",(996,height),"#0a0d10")
    d = ImageDraw.Draw(board)
    for i,(lo,hi) in enumerate(layers):
        a,b = 166+332*(i%3),178+340*(i//3)
        d.text((a,b-169),f"{output.stem.upper()}    /    Y {lo:02d} - {hi:02d}",
               label,ImageFont.load_default(14),anchor="ma")
        for (x,y,z),block in sorted(cells.items(),key=lambda item:item[0][1]):
            if lo<=y<=hi:
                u,v = a+x*step-step//2,b+z*step-step//2
                d.rectangle((u,v,u+step-2,v+step-2),colors[block])
                if block.endswith("_stairs") and (step > 10 or x%2 == 0):
                    d.text((u+step//2,v+step//2),str(y),"#0a0d10",ImageFont.load_default(10),anchor="mm")
    legend = ("GOLD: PIER    ·    IVORY: STAIRS / CRYSTAL    ·    RED: COVER    ·    CORAL: CHEST / ALTAR"
              if treasury else "GOLD: STAIR Y    ·    IVORY: CHEST    ·    JADE: CRYSTAL    ·    VIOLET: ALTAR")
    if "sincrown:fissure_bricks" in colors:
        legend = "PEACH: STAIR Y   ·   IVORY: CHEST   ·   CORAL: COVER   ·   AMBER: ANVIL / ALTAR   ·   RED: CRYSTAL"
    d.text((498,height-24),"NORTH UP    /    "+legend, label,ImageFont.load_default(14),anchor="ma")
    save_png(board,output)


def sheet(textures, output, columns=4):
    """Show images at exactly 4× magnification with nearest-neighbour sampling."""
    images = [(p.stem, Image.open(p).convert("RGBA")) for p in textures]
    if not images or columns < 1:
        raise ValueError("expected textures and positive column count")
    cols = min(columns, len(images))
    w = max(156, max(im.width for _, im in images)*4+24)
    h = max(im.height for _, im in images)*4+54
    board = Image.new("RGB", (w*cols, h*((len(images)+cols-1)//cols)), "#0A0D10")
    draw = ImageDraw.Draw(board)
    for i, (label, im) in enumerate(images):
        x, y = i%cols*w, i//cols*h
        draw.rectangle((x+2, y+2, x+w-3, y+h-3), "#1A2228")
        scaled = im.resize((im.width*4, im.height*4), Image.Resampling.NEAREST)
        board.paste(scaled, (x+(w-scaled.width)//2, y+(h-26-scaled.height)//2), scaled)
        draw.text((x+w//2, y+h-28), label, "#B8FFF0", ImageFont.load_default(13), anchor="ma")
    save_png(board, output)
    return board


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("geo", type=Path)
    parser.add_argument("texture", type=Path)
    parser.add_argument("mask", type=Path)
    parser.add_argument("--animation", type=Path)
    parser.add_argument("--clip")
    parser.add_argument("--time", type=float, default=0.)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    render(args.geo, args.texture, args.mask, args.out or PREVIEWS / args.texture.name,
           args.animation, args.clip, args.time)
