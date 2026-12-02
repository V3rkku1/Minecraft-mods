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
bird = {(3, 6), (12, 6), (3, 7), (4, 7), (7, 7), (8, 7), (11, 7), (12, 7)} | {(x, 8) for x in range(4, 12)} \
    | {(x, 9) for x in range(5, 11)} | {(x, 10) for x in range(6, 10)} | {(7, 11), (8, 11), (6, 12), (7, 12), (8, 12), (9, 12)}
for x in range(2, 14):
    for y in range(16):
        if not shield_shape(x, y): continue
        edge = not all(shield_shape(x + dx, y + dy) and 2 <= x + dx <= 13 and 0 <= y + dy for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        front[x, y] = (200, 205, 215) if edge else (250, 210, 60) if (x, y) in tri else (200, 30, 40) if (x, y) in bird else (40, 60, 150)
        back[x, y] = (200, 205, 215) if edge else (120, 125, 135)

sword.resize((128, 128), Image.NEAREST).save(OUT + "icon.png")

# ---------- 3D models: each box face shows one 16x16 region of parts.png (64x64, 16 regions) ----------
import math, random
rnd = random.Random(3)


def jit(c, a=6): return tuple(max(0, min(255, int(v + rnd.uniform(-a, a)))) for v in c)
def mix(c, k): return tuple(max(0, min(255, int(v * k))) for v in c)


BLADE_X = [250, 236, 205, 190, 214, 228, 240, 252, 252, 236, 222, 206, 186, 200, 232, 248]  # edge, bevel, ridge, bevel, edge
REGIONS = [
    lambda x, y: jit((215 + (y % 4 == 0) * 12,) * 2 + (228,), 5),                          # SILVER brushed
    lambda x, y: jit((150, 160, 185), 5),                                                   # STEEL
    lambda x, y: jit(mix((62, 80, 205), 1.15 - abs(x - 7.5) / 25 - y / 60), 4),             # BLUE rounded shading
    lambda x, y: jit(mix((35, 42, 125), 1.1 - y / 50), 4),                                  # DARKBLUE
    lambda x, y: jit(mix((245, 200, 60), 1.15 - (x + y) / 60), 4),                          # GOLD with highlight
    lambda x, y: (100, 65, 165) if (x + y) % 6 < 4 else (62, 38, 112),                      # PURPLE grip wrap
    lambda x, y: jit((70, 110, 220), 5), lambda x, y: jit((120, 160, 240), 5), lambda x, y: (20, 25, 60),  # OC, OCLIGHT, HOLE
    lambda x, y: jit(mix((205, 32, 42), 1.1 - y / 50), 4),                                  # RED
    lambda x, y: (70, 42, 24) if y % 5 == 2 and x % 3 == 0 else jit((112, 72, 42), 7),      # LEATHER with stitching
    lambda x, y: jit((BLADE_X[x],) * 2 + (min(255, BLADE_X[x] + 8),), 3),                   # BLADE
    lambda x, y: jit((130, 140, 165) if 5 < x < 10 else (180, 188, 205), 3),                # FULLER groove
]
SILVER, STEEL, BLUE, DARKBLUE, GOLD, PURPLE, OC, OCLIGHT, HOLE, RED, LEATHER, BLADE, FULLER = range(len(REGIONS))
parts = Image.new("RGBA", (64, 64))
for i, f in enumerate(REGIONS):
    for x in range(16):
        for y in range(16): parts.putpixel((i % 4 * 16 + x, i // 4 * 16 + y), f(x, y) + (255,))
parts.save(OUT + "textures/item/parts.png")


def box(region, frm, to, rot=None):
    u, v = region % 4 * 4, region // 4 * 4
    e = {"from": frm, "to": to, "faces": {f: {"uv": [u, v, u + 4, v + 4], "texture": "#p"}
                                         for f in ("north", "south", "east", "west", "up", "down")}}
    if rot: e["rotation"] = {"axis": rot[0], "angle": rot[1], "origin": rot[2]}
    return e


def model3d(name, elements, display):
    with open(OUT + f"models/item/{name}.json", "w") as f:
        json.dump({"textures": {"p": "hyrulegear:item/parts", "particle": f"hyrulegear:item/{name}"},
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
    box(GOLD, [7, -1.4, 7], [9, -0.6, 9], D), box(GOLD, [7.3, -0.6, 7.3], [8.7, 0.3, 8.7], D),   # pommel cap + neck
    box(BLUE, [7.6, -1.8, 7.6], [8.4, -1.4, 8.4], D),                                           # pommel stud
    box(PURPLE, [7.4, 0.3, 7.4], [8.6, 4, 8.6], D),                                             # wrapped grip
    box(GOLD, [7.2, 4, 7.2], [8.8, 4.4, 8.8], D),                                               # collar
    box(BLUE, [6.2, 4.4, 7], [9.8, 5.9, 9], D), box(GOLD, [6.2, 5.9, 7.1], [9.8, 6.15, 8.9], D),  # guard + gold trim
    box(GOLD, [7.35, 4.55, 9], [8.65, 5.75, 9.2], D), box(BLUE, [7.65, 4.85, 9.2], [8.35, 5.45, 9.35], D),   # gem front
    box(GOLD, [7.35, 4.55, 6.8], [8.65, 5.75, 7], D), box(BLUE, [7.65, 4.85, 6.65], [8.35, 5.45, 6.8], D),   # gem back
    box(BLUE, [4.6, 4.6, 7.4], [6.2, 5.7, 8.6], D), box(BLUE, [9.8, 4.6, 7.4], [11.4, 5.7, 8.6], D),         # wings
    box(DARKBLUE, [3.8, 5, 7.5], [4.8, 6.6, 8.5], D), box(DARKBLUE, [11.2, 5, 7.5], [12.2, 6.6, 8.5], D),    # wing bends
    box(DARKBLUE, [3.4, 6.6, 7.6], [4.4, 7.8, 8.4], D), box(DARKBLUE, [11.6, 6.6, 7.6], [12.6, 7.8, 8.4], D),  # wing tips
    box(BLADE, [7, 6.15, 7.75], [9, 15.4, 8.25], D),                                            # blade
    box(FULLER, [7.6, 7.6, 7.68], [8.4, 13.2, 8.32], D),                                        # fuller
    box(BLADE, [7.3, 15.4, 7.8], [8.7, 16.3, 8.2], D), box(BLADE, [7.65, 16.3, 7.85], [8.35, 17.1, 8.15], D),  # tapered tip
    # gold triangle crest engraved on both sides of the blade base
    *[box(GOLD, [x, y, z], [x + 0.5, y + 0.45, z + 0.06], D) for x, y in ((7.75, 7.1), (7.5, 6.6), (8, 6.6)) for z in (8.25, 7.69)],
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
# Faces are 32x32 (2 px per model unit) for detail; the 16-grid `front` map above still decides the shape and raised parts.
RIM, GOLDC, REDC = (200, 205, 215), (250, 210, 60), (200, 30, 40)


def face32(name, f):
    img = Image.new("RGBA", (32, 32))
    for px in range(32):
        for py in range(32):
            cell = (px // 2, py // 2)
            if cell in front: img.putpixel((px, py), f(px, py, cell, front[cell]) + (255,))
    img.save(OUT + f"textures/item/{name}.png")


def same(cell, dx, dy): return front.get((cell[0] + dx, cell[1] + dy)) == front[cell]


def front_px(px, py, cell, c):
    sx, sy = px % 2, py % 2
    if c == RIM:  # bright outer bevel, darker inner line
        out = lambda dx, dy: (cell[0] + dx, cell[1] + dy) not in front
        outer = (sx == 0 and out(-1, 0)) or (sx == 1 and out(1, 0)) or (sy == 0 and out(0, -1)) or (sy == 1 and out(0, 1))
        return jit((238, 242, 250) if outer else (165, 172, 190), 4)
    if c in (GOLDC, REDC):  # lit from top-left, dark edge toward bottom-right
        edge = (sx == 1 and not same(cell, 1, 0)) or (sy == 1 and not same(cell, 0, 1))
        lit = (sx == 0 and not same(cell, -1, 0)) or (sy == 0 and not same(cell, 0, -1))
        k = 0.62 if edge else 1.18 if lit else 1.0
        if c == REDC and (px + py) % 3 == 0 and not edge: k *= 0.85  # feather texture
        return mix(c, k)
    lattice = (px + py) % 8 == 0 or (px - py) % 8 == 0
    return jit(mix((48, 70, 175), (1.12 - py / 90) * (1.12 if lattice else 1)), 3)


def back_px(px, py, cell, c):
    if c == RIM: return jit((190, 196, 208), 4)
    return jit((112 + (py % 3 == 0) * 8 + (px in (15, 16)) * -25,) * 2 + (128,), 4)  # brushed plate, centre seam


face32("hylian_shield", front_px)
face32("hylian_shield_back", back_px)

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
# Raised rim, crest and bird: runs of same-coloured front cells become boxes standing out, their fronts showing the face texture.
for r in range(16):
    c = 2
    while c < 14:
        color = front.get((c, r))
        end = c + 1
        while end < 14 and front.get((end, r)) == color: end += 1
        raised = {RIM: (SILVER, 0.45), GOLDC: (GOLD, 0.3), REDC: (RED, 0.2)}.get(color)
        if raised:
            e = box(raised[0], [c - 8, 7 - r, 2], [end - 8, 8 - r, 2 + raised[1]])
            e["faces"]["south"] = {"uv": [c, r, end, r + 1], "texture": "#front"}
            shield.append(e)
        c = end
# Gold rivets on the rim.
for x, y in ((-5.5, 7.5), (5.5, 7.5), (0, 7.5), (-5.5, 3), (5.5, 3), (-5.5, -1.5), (5.5, -1.5), (-3, -4.5), (3, -4.5)):
    shield.append(box(GOLD, [x - 0.3, y - 0.3, 2.45], [x + 0.3, y + 0.3, 2.75]))
# Back: two leather straps and the handle (posts + grip), where vanilla's handle is.
for y in (3.5, -3.5): shield.append(box(LEATHER, [-5, y - 0.6, 0.2], [5, y + 0.6, 0.5]))
shield += [box(LEATHER, [-1, 2, -5], [1, 3, 0.2]), box(LEATHER, [-1, -3, -5], [1, -2, 0.2]),
           box(LEATHER, [-1.2, -3, -5.5], [1.2, 3, -4.5])]
tex = {"front": "hyrulegear:item/hylian_shield", "back": "hyrulegear:item/hylian_shield_back", "p": "hyrulegear:item/parts",
       "particle": "hyrulegear:item/hylian_shield"}
gui = {"rotation": [15, -25, -5], "translation": [2, 3, 0], "scale": [0.65] * 3}


def model(name, display, extra={}):
    with open(OUT + f"models/item/{name}.json", "w") as f:
        json.dump({"gui_light": "front", "textures": tex, "elements": shield, "display": display, **extra}, f, indent=1)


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

# Same assets for the 1.21.1 port.
import shutil
shutil.copytree(OUT, "../hyrule-gear-1.21/" + OUT, dirs_exist_ok=True)
