"""Generates the item textures, the icon and the shield models. Run: python3 textures.py (needs Pillow)."""
import json
from PIL import Image

OUT = "src/main/resources/assets/hyrulegear/"
OUTLINE = (28, 28, 48, 255)


def save(name, px, outline=True):
    """px: {(x, y): rgb}. Transparent pixels touching a filled one become the dark outline."""
    img = Image.new("RGBA", (16, 16))
    for (x, y), c in px.items(): img.putpixel((x, y), c + (255,))
    if outline:
        for x in range(16):
            for y in range(16):
                if (x, y) not in px and any((x + dx, y + dy) in px for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                    img.putpixel((x, y), OUTLINE)
    img.save(OUT + f"textures/item/{name}.png")
    return img


# Master Sword: diagonal blade, winged blue guard, yellow gem, purple grip.
s = {}
for i in range(9):
    s[6 + i, 9 - i] = (232, 238, 248)
    if i < 8: s[7 + i, 9 - i] = (160, 172, 196)
for p in ((4, 9), (3, 8), (2, 7), (3, 6), (6, 11), (7, 12), (8, 13), (9, 12)): s[p] = (64, 80, 200)
s[5, 10] = (250, 210, 60)
for p in ((4, 11), (3, 12), (2, 13)): s[p] = (110, 70, 170)
s[1, 14] = (250, 210, 60)
sword = save("master_sword", s)

# Ocarina: blue clay body with finger holes and a mouthpiece.
o = {}
for x in range(16):
    for y in range(16):
        if ((x - 8.5) / 6) ** 2 + ((y - 9.5) / 4) ** 2 <= 1:
            o[x, y] = (70, 110, 220) if y > 8 else (110, 150, 240)
for p in ((3, 5), (4, 5), (3, 4), (4, 4), (2, 3)): o[p] = (150, 175, 245)
for p in ((7, 8), (10, 8), (12, 10), (8, 11)): o[p] = (25, 30, 70)
o[9, 10] = (250, 210, 60)
save("ocarina", o)


# Hylian Shield (cols 2..13 are the face; the model maps those 12x16 pixels onto the plate).
def shield_shape(x, y):
    w = 6 if y < 10 else 6 - (y - 9)
    return abs(x + 0.5 - 8) < w + (y >= 10) * 0.5


front, back = {}, {}
tri = {(7, 2), (8, 2), (6, 3), (7, 3), (8, 3), (9, 3), (5, 4), (6, 4), (9, 4), (10, 4)} | {(x, 5) for x in range(4, 12)}
bird = {(4, 7), (11, 7), (4, 8), (5, 8), (10, 8), (11, 8)} | {(x, 9) for x in range(5, 11)} | {(7, 10), (8, 10), (7, 11), (8, 11)}
for x in range(2, 14):
    for y in range(16):
        if not shield_shape(x, y): continue
        edge = not all(shield_shape(x + dx, y + dy) and 2 <= x + dx <= 13 and 0 <= y + dy for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        front[x, y] = (200, 205, 215) if edge else (250, 210, 60) if (x, y) in tri else (200, 30, 40) if (x, y) in bird else (40, 60, 150)
        back[x, y] = (200, 205, 215) if edge else (120, 125, 135)
save("hylian_shield", front, outline=False)
save("hylian_shield_back", back, outline=False)

sword.resize((128, 128), Image.NEAREST).save(OUT + "icon.png")

# Shield models: one 12x16x1 plate placed like the vanilla shield, so vanilla's display transforms fit.
plate = {"from": [-6, -8, 1], "to": [6, 8, 2], "faces": {
    "south": {"uv": [2, 0, 14, 16], "texture": "#front"}, "north": {"uv": [14, 0, 2, 16], "texture": "#back"},
    **{f: {"uv": [2, 0, 3, 16], "texture": "#back"} for f in ("east", "west")},
    **{f: {"uv": [2, 0, 14, 1], "texture": "#back"} for f in ("up", "down")}}}
tex = {"front": "hyrulegear:item/hylian_shield", "back": "hyrulegear:item/hylian_shield_back", "particle": "hyrulegear:item/hylian_shield"}
gui = {"rotation": [15, -25, -5], "translation": [2, 3, 0], "scale": [0.65] * 3}


def model(name, display, extra={}):
    with open(OUT + f"models/item/{name}.json", "w") as f:
        json.dump({"gui_light": "front", "textures": tex, "elements": [plate], "display": display, **extra}, f, indent=2)


# Vanilla shield.json / shield_blocking.json transforms.
model("hylian_shield", {
    "thirdperson_righthand": {"rotation": [0, 90, 0], "translation": [10, 6, -4]},
    "thirdperson_lefthand": {"rotation": [0, 90, 0], "translation": [10, 6, 12]},
    "firstperson_righthand": {"rotation": [0, 180, 5], "translation": [-10, 2, -10], "scale": [1.25] * 3},
    "firstperson_lefthand": {"rotation": [0, 180, 5], "translation": [10, 0, -10], "scale": [1.25] * 3},
    "gui": gui,
    "fixed": {"rotation": [0, 180, 0], "translation": [-2, 4, -5], "scale": [0.5] * 3},
    "ground": {"translation": [4, 4, 2], "scale": [0.25] * 3}},
    {"overrides": [{"predicate": {"blocking": 1}, "model": "hyrulegear:item/hylian_shield_blocking"}]})
model("hylian_shield_blocking", {
    "thirdperson_righthand": {"rotation": [45, 135, 0], "translation": [3.51, 11, -2]},
    "thirdperson_lefthand": {"rotation": [45, 135, 0], "translation": [13.51, 3, 5]},
    "firstperson_righthand": {"rotation": [0, 180, -5], "translation": [-15, 5, -11], "scale": [1.25] * 3},
    "firstperson_lefthand": {"rotation": [0, 180, -5], "translation": [5, 5, -11], "scale": [1.25] * 3},
    "gui": gui})
for n, parent in (("master_sword", "handheld"), ("ocarina", "generated")):
    with open(OUT + f"models/item/{n}.json", "w") as f:
        json.dump({"parent": f"minecraft:item/{parent}", "textures": {"layer0": f"hyrulegear:item/{n}"}}, f)
