"""Generates the item textures, the icon and the 3D item models. Run: python3 textures.py (needs Pillow)."""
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

# ---------- 3D sword and ocarina: solid-colour boxes, each face sampling one swatch of palette.png ----------
COLORS = [(225, 230, 240), (150, 160, 185), (60, 75, 200), (35, 40, 120), (245, 200, 60), (100, 65, 165),
          (70, 110, 220), (120, 160, 240), (20, 25, 60), (200, 30, 40), (110, 70, 40)]
SILVER, STEEL, BLUE, DARKBLUE, GOLD, PURPLE, OC, OCLIGHT, HOLE, RED, LEATHER = range(len(COLORS))
pal = {(c % 4 * 4 + dx, c // 4 * 4 + dy): rgb for c, rgb in enumerate(COLORS) for dx in range(4) for dy in range(4)}
save("palette", pal, outline=False)


def box(color, frm, to, rot=None):
    u, v = color % 4 * 4, color // 4 * 4
    e = {"from": frm, "to": to, "faces": {f: {"uv": [u + 1, v + 1, u + 3, v + 3], "texture": "#p"}
                                         for f in ("north", "south", "east", "west", "up", "down")}}
    if rot: e["rotation"] = {"axis": rot[0], "angle": rot[1], "origin": rot[2]}
    return e


def model3d(name, elements, display):
    with open(OUT + f"models/item/{name}.json", "w") as f:
        json.dump({"textures": {"p": "hyrulegear:item/palette", "particle": f"hyrulegear:item/{name}"},
                   "elements": elements, "display": display}, f, indent=1)


# Vanilla item/generated + item/handheld transforms (a parent with builtin/generated would ignore our elements).
BASE = {"ground": {"translation": [0, 2, 0], "scale": [0.5] * 3}, "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7]},
        "fixed": {"rotation": [0, 180, 0]}}
FIRST = {"firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68] * 3},
         "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.68] * 3}}
HANDHELD = {**BASE, **FIRST, "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4, 0.5], "scale": [0.85] * 3},
            "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4, 0.5], "scale": [0.85] * 3}}
GENERATED = {**BASE, **FIRST, "thirdperson_righthand": {"translation": [0, 3, 1], "scale": [0.55] * 3},
             "thirdperson_lefthand": {"translation": [0, 3, 1], "scale": [0.55] * 3}}

# Sword built upright along y, then every box tilted 45 degrees so it lies on the same diagonal as a vanilla sword.
D = ("z", -45, [8, 8, 8])
sword3d = [
    box(GOLD, [7.25, -1.2, 7.25], [8.75, 0.3, 8.75], D),            # pommel
    box(PURPLE, [7.4, 0.3, 7.4], [8.6, 4.3, 8.6], D),               # grip
    box(BLUE, [6.3, 4.3, 7], [9.7, 5.8, 9], D),                     # guard
    box(GOLD, [7.5, 4.6, 9], [8.5, 5.5, 9.3], D),                   # gem
    box(BLUE, [4.3, 4.6, 7.4], [6.3, 5.6, 8.6], D), box(BLUE, [9.7, 4.6, 7.4], [11.7, 5.6, 8.6], D),     # wings
    box(DARKBLUE, [3.5, 5, 7.5], [4.5, 7.2, 8.5], D), box(DARKBLUE, [11.5, 5, 7.5], [12.5, 7.2, 8.5], D),  # wing tips
    box(SILVER, [7, 5.8, 7.75], [9, 15.5, 8.25], D),                # blade
    box(STEEL, [7.75, 5.8, 7.65], [8.25, 13, 8.35], D),             # fuller
    box(SILVER, [7.4, 15.5, 7.8], [8.6, 16.5, 8.2], D), box(SILVER, [7.75, 16.5, 7.85], [8.25, 17.2, 8.15], D),  # tip
]
model3d("master_sword", sword3d, HANDHELD)

ocarina3d = [
    box(OC, [3, 5, 6], [13, 11, 10]), box(OC, [2, 6, 6.5], [14, 10, 9.5]), box(OC, [4, 4, 6.5], [12, 12, 9.5]),
    box(OC, [4, 6, 5.5], [12, 10, 10.5]),                            # rounded body
    box(OCLIGHT, [0.5, 10, 7.2], [4, 11.6, 8.8], ("z", 22.5, [4, 10, 8])),  # mouthpiece
    *[box(HOLE, [x, y, 10.5], [x + 1, y + 1, 10.7]) for x, y in ((5, 8), (7.5, 9), (10, 8), (8.5, 6.5))],
    box(HOLE, [7.5, 11, 7.5], [8.5, 12.2, 8.5]),  # top hole
    box(GOLD, [5.5, 5.8, 10.5], [6.5, 6.8, 10.7]),                   # gold mark
]
model3d("ocarina", ocarina3d, GENERATED)


# ---------- 3D Hylian Shield, placed like the vanilla shield (x -6..6, front facing +z) so vanilla's transforms fit ----------
# Body: stepped to the texture's outline, front/back faces textured, 1.5 px thick. Texture col c, row r -> x = c - 8, y = 7 - r.
shield = []
rows = {}
for r in range(16):
    cols = [c for c in range(2, 14) if shield_shape(c, r)]
    if cols: rows.setdefault((cols[0], cols[-1] + 1), []).append(r)
for (c0, c1), rs in rows.items():
    r0, r1 = min(rs), max(rs) + 1
    e = box(SILVER, [c0 - 8, 8 - r1, 0.5], [c1 - 8, 8 - r0, 2])
    e["faces"]["south"] = {"uv": [c0, r0, c1, r1], "texture": "#front"}
    e["faces"]["north"] = {"uv": [c1, r0, c0, r1], "texture": "#back"}
    shield.append(e)
# Raised rim, crest and bird: runs of same-coloured front pixels become boxes standing out from the face.
for r in range(16):
    c = 2
    while c < 14:
        color = front.get((c, r))
        end = c + 1
        while end < 14 and front.get((end, r)) == color: end += 1
        raised = {(200, 205, 215): (SILVER, 0.4), (250, 210, 60): (GOLD, 0.3), (200, 30, 40): (RED, 0.2)}.get(color)
        if raised: shield.append(box(raised[0], [c - 8, 7 - r, 2], [end - 8, 8 - r, 2 + raised[1]]))
        c = end
shield.append(box(LEATHER, [-1, -3, -5], [1, 3, 0.5]))  # handle, same size and place as vanilla's
tex = {"front": "hyrulegear:item/hylian_shield", "back": "hyrulegear:item/hylian_shield_back", "p": "hyrulegear:item/palette",
       "particle": "hyrulegear:item/hylian_shield"}
gui = {"rotation": [15, -25, -5], "translation": [2, 3, 0], "scale": [0.65] * 3}


def model(name, display, extra={}):
    with open(OUT + f"models/item/{name}.json", "w") as f:
        json.dump({"gui_light": "front", "textures": tex, "elements": shield, "display": display, **extra}, f, indent=1)


# Vanilla shield.json / shield_blocking.json transforms.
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
