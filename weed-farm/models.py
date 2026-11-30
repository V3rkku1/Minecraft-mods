"""Generates the plant/item models and textures. Run from weed-farm/: python3 models.py (needs numpy and Pillow).

Plant: stem + branches as thin boxes, fan leaves as two-sided flat quads tilted 22.5 deg, buds as stacked boxes.
Vanilla JSON models only (no extra renderer): rotations are limited to one axis and 22.5 deg steps.
"""
import json, math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

OUT = "src/main/resources/assets/weedfarm/"
rng = random.Random(7)


# ---------- textures ----------
def save(img, path): img.save(OUT + "textures/" + path + ".png")


def leaf_texture(fingers, size=64, spread=180, ss=4):
    """Palmate cannabis leaf pointing up (tip at top), petiole at bottom centre. Serrated lanceolate leaflets."""
    S = size * ss
    mask = Image.new("L", (S, S), 0)
    vein = Image.new("L", (S, S), 0)
    d, dv = ImageDraw.Draw(mask), ImageDraw.Draw(vein)
    base = (S / 2, S * 0.97)
    for i in range(fingers):
        t = i / (fingers - 1) - 0.5 if fingers > 1 else 0
        ang = math.radians(-90 + t * spread)                      # -90 = straight up
        length = S * (0.92 - 0.55 * abs(t) ** 1.3 * 2) * (0.5 if fingers == 1 else 1)
        if fingers == 1: length = S * 0.9
        width = length * 0.16
        ux, uy = math.cos(ang), math.sin(ang)
        px, py = -uy, ux
        left, right = [], []
        steps = 40
        for k in range(steps + 1):
            s = k / steps
            w = width * math.sin(math.pi * s ** 0.8) * (1 - 0.15 * s)
            w *= 1 + (0.25 if k % 3 == 0 and 0.1 < s < 0.95 else 0)   # serrations
            cx, cy = base[0] + ux * length * s, base[1] + uy * length * s
            left.append((cx + px * w, cy + py * w)); right.append((cx - px * w, cy - py * w))
        d.polygon(left + right[::-1], fill=255)
        dv.line([base, (base[0] + ux * length * 0.9, base[1] + uy * length * 0.9)], fill=255, width=ss)
    d.line([base, (S / 2, S)], fill=255, width=2 * ss)  # petiole
    mask = mask.resize((size, size), Image.LANCZOS)
    vein = vein.resize((size, size), Image.LANCZOS)
    a, v = np.asarray(mask) / 255, np.asarray(vein) / 255
    y = np.linspace(0, 1, size)[:, None]
    noise = np.array([[rng.uniform(-8, 8) for _ in range(size)] for _ in range(size)])
    r = 38 + 20 * y + noise * 0.6 + 60 * v
    g = 92 + 38 * (1 - y) + noise + 75 * v
    b = 30 + 8 * y + noise * 0.4 + 40 * v
    # darker near edges (fake depth) using blurred mask
    edge = np.asarray(mask.filter(ImageFilter.GaussianBlur(1.2))) / 255
    shade = 0.7 + 0.3 * edge
    rgb = np.stack([r * shade, g * shade, b * shade], -1).clip(0, 255)
    alpha = np.where(a > 0.45, 255, 0)                        # cutout layer wants hard alpha
    return Image.fromarray(np.dstack([rgb, alpha]).astype(np.uint8), "RGBA")


def bud_texture(size=32):
    """Dense calyx clusters, frosty trichomes, orange pistils."""
    img = Image.new("RGBA", (size, size))
    px = img.load()
    for y in range(size):
        for x in range(size):
            px[x, y] = (70 + rng.randint(-10, 10), 112 + rng.randint(-12, 12), 52 + rng.randint(-8, 8), 255)
    d = ImageDraw.Draw(img)
    for _ in range(55):  # calyxes: small rounded blobs with light top, dark rim
        cx, cy, r = rng.uniform(0, size), rng.uniform(0, size), rng.uniform(1.5, 3.2)
        tint = rng.choice([(118, 162, 82), (132, 176, 96), (104, 150, 74), (150, 186, 104)])
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(tint[0] - 45, tint[1] - 40, tint[2] - 35))
        d.ellipse([cx - r + 0.7, cy - r + 0.5, cx + r - 0.9, cy + r - 1.1], fill=tint)
    for _ in range(14):  # pistils: short curly orange hairs
        x, y = rng.uniform(0, size), rng.uniform(0, size)
        col = rng.choice([(214, 120, 48), (190, 96, 40), (232, 150, 70)])
        for _ in range(4):
            nx, ny = x + rng.uniform(-1.6, 1.6), y + rng.uniform(-1.6, 1.6)
            d.line([(x, y), (nx, ny)], fill=col); x, y = nx, ny
    for _ in range(110):  # trichome frost
        x, y = rng.randrange(size), rng.randrange(size)
        r, g, b, _ = px[x, y]
        px[x, y] = (min(255, r + 90), min(255, g + 80), min(255, b + 95), 255)
    return img


def tex(size, f):
    img = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            img.putpixel((x, y), tuple(int(max(0, min(255, c))) for c in f(x, y)) + (255,))
    return img


def n(a=6): return rng.uniform(-a, a)


save(leaf_texture(7), "block/fan_leaf")
save(leaf_texture(5, spread=170), "block/fan_leaf_small")
save(leaf_texture(3, spread=110), "block/leaf_young")
save(leaf_texture(1), "block/sugar_leaf")
coty = Image.new("RGBA", (16, 16)); ImageDraw.Draw(coty).ellipse([4, 1, 12, 15], fill=(96, 150, 66, 255)); save(coty, "block/cotyledon")
save(bud_texture(), "block/bud")
save(tex(16, lambda x, y: [72 + n(4) + 14 * (x % 4 == 1), 108 + n(5) + 10 * (x % 4 == 1), 48 + n(3)]), "block/stem")
save(bud_texture(), "item/bud")
save(tex(16, lambda x, y: [236 + n(3) - 8 * ((x + y) % 5 == 0)] * 2 + [226 + n(3) - 8 * ((x + y) % 5 == 0)]), "item/paper")  # rolled paper, faint spiral seam
save(tex(16, lambda x, y: [196 + n(5) - 30 * (y % 4 == 0), 168 + n(5) - 26 * (y % 4 == 0), 120 + n(4) - 20 * (y % 4 == 0)]), "item/filter")  # rolled cardboard crutch
save(tex(16, lambda x, y: rng.choice([[255, 110, 30], [255, 70, 20], [200, 40, 10], [90, 86, 82], [140, 136, 130]])), "item/ember")
seed = Image.new("RGBA", (16, 16)); ds = ImageDraw.Draw(seed)  # seeds: mottled brown teardrops
for cx, cy in [(5, 5), (10, 4), (7, 10), (12, 11), (3, 12)]:
    ds.ellipse([cx - 2, cy - 1.5, cx + 2, cy + 2], fill=(88, 70, 46, 255), outline=(52, 40, 26, 255))
    ds.point([(cx - 1, cy - 1), (cx + 1, cy + 1)], fill=(150, 128, 96, 255))
save(seed, "item/weed_seeds")


# ---------- geometry ----------
def el(t, frm, to, faces=None, axis=None, angle=0, origin=None, shade=True):
    e = {"from": [round(v, 3) for v in frm], "to": [round(v, 3) for v in to],
         "faces": faces or {f: {"texture": "#" + t} for f in ("north", "south", "east", "west", "up", "down")}}
    # Explicit UVs: auto-UV comes from the coordinates and samples neighbouring atlas sprites outside 0..16.
    dx, dy, dz = (min(16, round(abs(b - a), 3)) for a, b in zip(frm, to))
    size = {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}
    for f, v in e["faces"].items(): v.setdefault("uv", [0, 0, 16, 16] if faces else [0, 0, *size[f]])
    if angle: e["rotation"] = {"angle": angle, "axis": axis, "origin": [round(v, 3) for v in origin]}
    if not shade: e["shade"] = False
    return e


def leaf(t, x, y, z, size, facing, tilt=22.5):
    """Flat two-sided leaf from (x,y,z) outward. facing: n/e/s/w = tilted up by `tilt`; ne/se/sw/nw = flat, yaw 45."""
    h = size * 0.5
    if len(facing) == 2:  # diagonal: lay along +x then yaw the element 45 deg around the stem
        yaw = {"ne": 45, "sw": 45, "nw": -45, "se": -45}[facing]
        sign = 1 if facing in ("ne", "se") else -1
        frm, to = ([x, y, z - h], [x + size, y, z + h]) if sign > 0 else ([x - size, y, z - h], [x, y, z + h])
        rot = 90 if sign > 0 else 270
        return el(t, frm, to, {"up": {"texture": "#" + t, "rotation": rot}, "down": {"texture": "#" + t, "rotation": rot}},
                  "y", yaw, [x, y, z])
    if facing == "e": frm, to, axis, ang, rot = [x, y, z - h], [x + size, y, z + h], "z", tilt, 90
    if facing == "w": frm, to, axis, ang, rot = [x - size, y, z - h], [x, y, z + h], "z", -tilt, 270
    if facing == "n": frm, to, axis, ang, rot = [x - h, y, z - size], [x + h, y, z], "x", -tilt, 0
    if facing == "s": frm, to, axis, ang, rot = [x - h, y, z], [x + h, y, z + size], "x", tilt, 180
    return el(t, frm, to, {"up": {"texture": "#" + t, "rotation": rot}, "down": {"texture": "#" + t, "rotation": rot}},
              axis, ang, [x, y, z])


def cola(x, y, z, height, width):
    """Bud spear: tapering stacked chunks, slightly offset so it looks lumpy."""
    out, cy = [], y
    while cy < y + height:
        k = 1 - (cy - y) / height
        w = max(1.0, width * (0.55 + 0.45 * k))
        ox, oz = rng.uniform(-0.3, 0.3), rng.uniform(-0.3, 0.3)
        out.append(el("bud", [x - w / 2 + ox, cy, z - w / 2 + oz], [x + w / 2 + ox, cy + 1.6, z + w / 2 + oz]))
        cy += 1.2
    for f in ("n", "e", "s", "w"):  # sugar leaves poking out of the bud
        out.append(leaf("sugar", x, y + height * 0.4, z, width * 0.9, f, 45 if f in "es" else 45))
    return out


def stem(x0, z0, y0, y1, w=1.0):
    return el("stem", [x0 - w / 2, y0, z0 - w / 2], [x0 + w / 2, y1, z0 + w / 2])


def write(name, elements, textures, parent=None, display=None):
    m = {"ambientocclusion": False, "textures": textures, "elements": elements}
    if parent: m["parent"] = parent
    if display: m["display"] = display
    json.dump(m, open(OUT + f"models/{name}.json", "w"), indent=1)


PLANT_TEX = {"particle": "weedfarm:block/fan_leaf", "stem": "weedfarm:block/stem", "fan": "weedfarm:block/fan_leaf",
             "fan5": "weedfarm:block/fan_leaf_small", "young": "weedfarm:block/leaf_young", "sugar": "weedfarm:block/sugar_leaf",
             "coty": "weedfarm:block/cotyledon", "bud": "weedfarm:block/bud"}
C = 8  # plant centre


def plant(nodes, top, buds):
    """nodes: [(height, leaf texture, size)]; opposite pairs, each pair turned 90 deg (decussate) and every other pair diagonal."""
    es = [stem(C, C, 0, top, 1.2 if top > 12 else 0.8)]
    pairs = [("e", "w"), ("n", "s"), ("ne", "sw"), ("nw", "se")]
    for i, (y, t, s) in enumerate(nodes):
        for f in pairs[i % 4]:
            es.append(leaf(t, C, y, C, s, f, 22.5 if i < len(nodes) - 1 else 45))
    if buds:
        es += cola(C, top - 7, C, 9, 3.2)
        for i, (y, _, s) in enumerate(nodes[-3:-1]):  # side branches with smaller colas
            for dx, dz in [(1, 0), (-1, 0)] if i % 2 else [(0, 1), (0, -1)]:
                bx, bz = C + dx * 3.5, C + dz * 3.5
                es.append(el("stem", [min(C, bx), y, min(C, bz) - 0.3] if dx else [C - 0.3, y, min(C, bz)],
                              [max(C, bx), y + 0.6, max(C, bz) + 0.3] if dx else [C + 0.3, y + 0.6, max(C, bz)]))
                es += cola(bx, y + 0.6, bz, 5, 2.2)
    return es


# Stage 0: seedling with cotyledons and first 3-finger leaves.
write("block/weed_stage0", [stem(C, C, 0, 4, 0.6), leaf("coty", C, 2.5, C, 3, "e"), leaf("coty", C, 2.5, C, 3, "w"),
                            leaf("young", C, 4, C, 5, "n", 45), leaf("young", C, 4, C, 5, "s", 45)], PLANT_TEX)
# Stage 1: young vegetative plant.
write("block/weed_stage1", plant([(2, "young", 5), (5, "fan5", 7), (8, "fan5", 6)], 9, False), PLANT_TEX)
# Stage 2: big vegetative bush.
write("block/weed_stage2", plant([(2, "fan", 11), (6, "fan", 10), (10, "fan", 9), (14, "fan5", 7), (17, "young", 5)], 18, False), PLANT_TEX)
# Stage 3: flowering, ready to harvest (taller than a block, like the real thing).
write("block/weed_stage3", plant([(2, "fan", 12), (7, "fan", 11), (12, "fan", 10), (17, "fan5", 8), (21, "fan5", 6), (24, "young", 4)], 28, True), PLANT_TEX)


# ---------- items ----------
GUI_BLOCK = {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}

rng.seed(11)
bud = [el("bud", [5, 2, 5], [11, 7, 11]), el("bud", [6, 6, 6], [10.5, 10, 10.5]), el("bud", [6.8, 9.5, 6.8], [9.6, 12.5, 9.6]),
       el("bud", [4, 3, 6.5], [6, 6.5, 9.5]), el("bud", [10, 3.5, 5.5], [12, 7, 8.5]), el("bud", [6.5, 4, 10], [9.5, 7.5, 12]),
       el("stem", [7.4, 0, 7.4], [8.6, 2.2, 8.6])]
for f in ("n", "e", "s", "w"): bud.append(leaf("sugar", 8, 6, 8, 4.5, f, 45))
write("item/weed_bud", bud, {"particle": "weedfarm:item/bud", "bud": "weedfarm:item/bud", "stem": "weedfarm:block/stem", "sugar": "weedfarm:block/sugar_leaf"},
      display={"gui": {"rotation": [25, 225, 0], "translation": [0, 0.5, 0], "scale": [1.05, 1.05, 1.05]},
               "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
               "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
               "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
               "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]}})

# Joint along +x: cardboard crutch at x=1..4, paper cone widening to the lit end at x=15.
joint = [el("filter", [1, 7.3, 7.3], [4, 8.7, 8.7])]
for i, (a, b) in enumerate([(4, 7), (7, 10), (10, 13), (13, 14.6)]):
    r = 0.75 + 0.18 * (i + 1)
    joint.append(el("paper", [a, 8 - r, 8 - r], [b, 8 + r, 8 + r]))
joint.append(el("ember", [14.6, 8 - 1.35, 8 - 1.35], [15.3, 8 + 1.35, 8 + 1.35], shade=False))
joint.append(el("paper", [14.9, 8.9, 7.0], [15.9, 9.6, 7.8]))  # twisted paper tip
write("item/joint", joint, {"particle": "weedfarm:item/paper", "paper": "weedfarm:item/paper", "filter": "weedfarm:item/filter", "ember": "weedfarm:item/ember"},
      display={"gui": {"rotation": [20, -30, 40], "translation": [0, 0, 0], "scale": [1.1, 1.1, 1.1]},
               "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
               "fixed": {"rotation": [0, 0, 45], "translation": [0, 0, 0], "scale": [1, 1, 1]},
               "thirdperson_righthand": {"rotation": [0, -90, 0], "translation": [0, 3, 1], "scale": [0.6, 0.6, 0.6]},
               "thirdperson_lefthand": {"rotation": [0, 90, 0], "translation": [0, 3, 1], "scale": [0.6, 0.6, 0.6]},
               "firstperson_righthand": {"rotation": [0, -100, 15], "translation": [1, 3, 0], "scale": [0.6, 0.6, 0.6]},
               "firstperson_lefthand": {"rotation": [0, 80, -15], "translation": [1, 3, 0], "scale": [0.6, 0.6, 0.6]}})

# Status effect icon (18x18, shown in inventory / top right).
Image.Image.save(leaf_texture(7, size=18, ss=8), OUT + "textures/mob_effect/high.png")
