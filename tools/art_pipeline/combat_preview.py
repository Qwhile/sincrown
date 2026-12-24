"""Recompose shipped UI art at compact and wide GUI sizes. No game assets are written."""
from PIL import Image, ImageDraw, ImageFont
from .common import ASSETS, PREVIEWS, read_json, save_png


def layout(w, h):
    lang = read_json(ASSETS / "lang/en_us.json")
    frame = Image.new("RGBA", (w, h), "#364351")
    draw = ImageDraw.Draw(frame)
    font = ImageFont.load_default(size=9)

    def art(name, x, y, width, height, folder="gui"):
        with Image.open(ASSETS / f"textures/{folder}/{name}.png") as sprite:
            frame.alpha_composite(sprite.convert("RGBA").resize((width, height), Image.Resampling.NEAREST), (x, y))

    def label(x, y, text, tint):
        draw.text((x, y), text, tint, font=font, anchor="mm")

    cx, cy = w // 2, h // 2
    art("wrath_title", 11, 3, 110, 16)
    label(66, 10, "Wrath  /  IV", "#FFC7B2")
    art("wrath_karma", 6, 15, 120, 14)
    art("wrath_flow", 17, 20, 86, 4)
    for i, skill in enumerate(("blood_cleave", "fissure_leap", "crimson_roar", "cataclysm_incarnate")):
        x = 10 + i * 29
        art("wrath_learned", x, 30, 26, 26)
        art(skill, x + 6, 36, 14, 14, "skill")
        art("keycap", x + 2, 53, 22, 13)
        label(x + 13, 59, "RVZB"[i], "#F0CC83")
    art("focus", 7, 27, 32, 32)
    draw.rectangle((100, 33, 119, 52), outline="#E73742")
    draw.line((102, 50, 117, 35), "#8C0617", 3)
    art("guidance", 134, 4, min(222, w-142), 36)
    label(134 + min(222, w-142)//2, 21, "06 / 08    Locate the watchtower", "#F0CC83")
    inset = 43 if w < 600 else 0
    size = min(140, h - 118 - inset, cx - 84)
    panel_y = max(45, min(108, h-73-inset-size))
    art("live_stats", w-7-size, panel_y, size, size)
    for i, row in enumerate(("Power", "Attack  31", "Armor  20", "Ward  12")):
        label(w-7-size//2, panel_y+size*(.09+i*.21), row, "#F0CC83")
    label(cx, cy, "+", "white")
    for i, tint in enumerate(("#FF6045", "#6CF4C5", "#F0CC83", "#CE90FF")):
        y = cy + 5 + i*2
        draw.line((cx-23, y, cx+22, y), "#151623")
        draw.line((cx-23, y, cx+19-i*8, y), tint)
    art("greed_title", cx-72, cy-43, 144, 16)
    label(cx, cy-36, "Elite   720 / 780    Armor 16", "#F0CC83")
    banner_y = cy-60 if h < 310 and inset else cy+25
    banner_w = min(144, max(100, w-260))
    art("hud_title", cx-banner_w//2, banner_y, banner_w, 17)
    label(cx, banner_y+8, "Cleave / Ward +12", "#D2E0E2")
    # Reserve vanilla health, experience and hotbar space.
    for i in range(9):
        draw.rectangle((cx-90+20*i, h-22, cx-71+20*i, h-3), "#161C23", "#AFB0B5")
    y = h-19-inset
    for key, args, tint in (("radar.sincrown.chest", ("NE", 9), "#FFCA42"),
                            ("proc.sincrown.detonate", (28, 9), "#FF6454"),
                            ("proc.sincrown.pair", (53,), "#DC99FF"),
                            ("proc.sincrown.pressure", (60, 28), "#2AD69F")):
        text = lang[key] % args
        text = text.replace("▲ ", "")
        width = min(cx-6, 196, int(font.getlength(text))+32)
        x = w-width-5
        art("hud_title", x, y, width, 15)
        draw.rectangle((x+5, y+2, x+6, y+12), tint)
        draw.polygon(((x+11,y+9),(x+14,y+4),(x+17,y+9)), tint)
        ink = Image.new("RGBA", (int(font.getlength(text))+2, 12))
        ImageDraw.Draw(ink).text((1, 0), text, tint, font=font)
        frame.alpha_composite(ink.resize((width-30, 12)), (x+19, y+1))
        y -= 15
    return frame


def build():
    for w, h in ((360, 240), (640, 360)):
        save_png(layout(w, h).resize((w*2, h*2), Image.Resampling.NEAREST), PREVIEWS / f"combat_{w}.png")


if __name__ == "__main__":
    build()
