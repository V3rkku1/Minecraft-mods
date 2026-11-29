"""Generates the weapon models and textures. Run: python3 models.py (needs numpy and Pillow).

Each weapon is a set of parts; the item model (inventory, third person) has all of them, and every part also gets
its own model so first-person rendering can move the magazine, slide/bolt and knife handles separately.
"""
import json, math, random
import numpy as np
from PIL import Image

OUT = "src/main/resources/assets/firearms/"
rng = random.Random(42)


# ---------- textures (16x16, item atlas) ----------
def texture(name, f):
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), tuple(int(max(0, min(255, c))) for c in f(x, y)) + (255,))
    img.save(OUT + f"textures/item/{name}.png")


def n(a=6): return rng.uniform(-a, a)


texture("gunmetal", lambda x, y: [44 + n(4) + (y == 0) * 18] * 2 + [50 + n(4)])                       # matte black steel
texture("steel", lambda x, y: [178 + n(5) - y * 2 + (x % 5 == 0) * 10] * 2 + [188 + n(5) - y * 2])     # brushed stainless
texture("dark", lambda x, y: [18 + n(3)] * 3)                                                         # bore, slots
texture("polymer", lambda x, y: [34 + n(9)] * 3)                                                      # textured grip
texture("blade", lambda x, y: [215 + n(4) - x * 1.5, 220 + n(4) - x * 1.5, 228 + n(4) - x])            # polished edge
texture("wood", lambda x, y: [118 + 22 * math.sin(x * 0.9 + math.sin(y * 0.6) * 2) + n(5),            # walnut grain
                              62 + 12 * math.sin(x * 0.9 + math.sin(y * 0.6) * 2) + n(4), 30 + n(3)])
texture("handle", lambda x, y: [60 + n(5), 64 + n(5), 74 + n(5)] if (x // 2 + y // 4) % 3 else [24, 24, 28])  # skeletonised handle


# ---------- geometry ----------
def box(tex, frm, to, axis=None, angle=0, origin=None):
    e = {"from": [round(v, 3) for v in frm], "to": [round(v, 3) for v in to], "tex": tex}
    if angle: e["rotation"] = {"angle": angle, "axis": axis, "origin": origin}
    return e


def rot_matrix(axis, deg):
    r = math.radians(deg); c, s = math.cos(r), math.sin(r)
    return {"x": np.array([[1, 0, 0], [0, c, -s], [0, s, c]]), "y": np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]]),
            "z": np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])}[axis]


def corners(e):
    (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
    pts = np.array([[x, y, z] for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)], float)
    if "rotation" in e:
        o = np.array(e["rotation"]["origin"], float)
        pts = (pts - o) @ rot_matrix(e["rotation"]["axis"], e["rotation"]["angle"]).T + o
    return pts


def euler_xyz(r):  # Minecraft display rotation: Rx * Ry * Rz
    return rot_matrix("x", r[0]) @ rot_matrix("y", r[1]) @ rot_matrix("z", r[2])


def element(e):
    j = {k: e[k] for k in ("from", "to")}
    if "rotation" in e: j["rotation"] = e["rotation"]
    # Explicit UVs: Minecraft's automatic ones follow the element's position, and parts outside 0..16 would then
    # sample neighbouring textures in the atlas (which showed up as see-through patches).
    w, h, d = (min(16, abs(b - a)) for a, b in zip(e["from"], e["to"]))
    size = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
    j["faces"] = {f: {"uv": [0, 0, round(u, 3), round(v, 3)], "texture": "#" + e["tex"]} for f, (u, v) in size.items()}
    return j


def write(name, elements, display=None):
    texs = sorted({e["tex"] for e in elements})
    m = {"gui_light": "front", "textures": {"particle": f"firearms:item/{texs[0]}", **{t: f"firearms:item/{t}" for t in texs}},
         "elements": [element(e) for e in elements]}
    if display: m["display"] = display
    json.dump(m, open(OUT + f"models/item/{name}.json", "w"), indent=1)


def display(elements, grip, hand_scale, hand_rot):
    pts = np.vstack([corners(e) for e in elements])
    lo, hi = pts.min(0), pts.max(0)
    center = (lo + hi) / 2

    def fit(rotation, size, extra=(0, 0, 0)):
        R = euler_xyz(rotation)
        ext = (hi - lo) @ np.abs(R.T)
        s = min(4, size / max(ext[0], ext[1]))
        t = -(R @ (s * (center - 8))) + np.array(extra)
        return {"rotation": rotation, "translation": [round(v, 2) for v in np.clip(t, -80, 80)], "scale": [round(s, 3)] * 3}

    # Hand space: -z runs down the arm, +y out of the palm side. Guns are held with both arms raised (crossbow pose),
    # so -z is forward and no rotation is needed; the knife hangs at your side, so it's turned to point forward (+y).
    t = np.clip(-(euler_xyz(hand_rot) @ (hand_scale * (np.array(grip) - 8))), -80, 80)
    hand = {"rotation": hand_rot, "translation": [round(v, 2) for v in t], "scale": [hand_scale] * 3}
    side = [0, -90, 0]  # muzzle to the right, right side facing you
    return {"thirdperson_righthand": hand, "thirdperson_lefthand": hand, "gui": fit(side, 15), "fixed": fit(side, 14),
            "ground": fit(side, 7, (0, 2, 0)), "head": fit(side, 10, (0, 10, 0))}


def weapon(name, parts, grip, hand_scale, hand_rot=(0, 0, 0)):
    allparts = [e for p in parts.values() for e in p]
    write(name, allparts, display(allparts, grip, hand_scale, list(hand_rot)))
    for part, els in parts.items(): write(f"{name}_{part}", els)


# ---------- .50 heavy pistol (1 px = 1 cm, muzzle toward -z) ----------
G = ("x", -22.5, [8, 8, 9.5])  # grip rake
pistol = {
    "body": [
        box("steel", [6.6, 9.4, -8], [9.4, 12.4, 1]),                 # fixed barrel, triangular look from the rib below
        box("steel", [7.0, 12.4, -8], [9.0, 12.9, 1]),
        box("steel", [7.5, 12.9, -8], [8.5, 13.2, 14]),               # top rib
        box("dark", [7.45, 10.4, -8.05], [8.55, 11.5, -7.6]),          # bore
        box("gunmetal", [7.6, 13.2, -7.6], [8.4, 14.0, -6.6]),         # front sight
        box("gunmetal", [6.7, 7.6, -6.5], [9.3, 9.4, 14.2]),           # frame / dust cover
        box("gunmetal", [7.3, 4.4, 2.0], [8.7, 7.6, 2.8]),             # trigger guard front
        box("gunmetal", [7.35, 4.4, 2.0], [8.65, 5.1, 7.0]),        # (inset so faces never overlap the front piece and flicker)             # trigger guard bottom
        box("steel", [7.65, 5.4, 4.4], [8.35, 7.6, 5.1], "x", -22.5, [8, 7.6, 4.8]),  # trigger
        box("gunmetal", [6.5, -3.0, 7.0], [9.5, 7.6, 12.6], *G),       # grip frame
        box("polymer", [6.3, -2.2, 7.5], [9.7, 6.6, 12.2], *G),        # grip panels
        box("gunmetal", [7.4, 11.0, 14.2], [8.6, 12.6, 15.0]),         # hammer
        box("steel", [6.5, 8.0, 1.5], [6.7, 8.9, 3.5]),                # slide stop
    ],
    "slide": [
        box("steel", [6.45, 9.4, 1], [9.55, 12.6, 14.2]),
        box("steel", [7.0, 12.6, 1], [9.0, 12.9, 14.2]),
        *[box("dark", [6.4, 9.8, z], [9.6, 12.2, z + 0.35]) for z in (10.2, 11.0, 11.8, 12.6, 13.4)],  # serrations
        box("gunmetal", [6.9, 12.9, 12.4], [7.6, 13.7, 13.4]),         # rear sight, two posts = notch
        box("gunmetal", [8.4, 12.9, 12.4], [9.1, 13.7, 13.4]),
        box("dark", [6.4, 11.0, 2.5], [6.5, 11.8, 6.0]),               # ejection port
    ],
    "mag": [
        box("gunmetal", [7.0, -3.0, 7.9], [9.0, 7.0, 11.7], *G),
        box("polymer", [6.7, -3.8, 7.2], [9.3, -3.0, 12.6], *G),       # baseplate
    ],
}
weapon("heavy_pistol", pistol, grip=[8, 3.5, 10.2], hand_scale=0.2)

# ---------- AK rifle (1 px = 2 cm) ----------
GR = ("x", -22.5, [8, 9.4, 14])
seg2_top = np.array([8, 5.6, 8.6])
d2 = rot_matrix("x", 22.5) @ np.array([0, -3.4, 0])
rifle = {
    "body": [
        box("gunmetal", [7.6, 11.2, -12.4], [8.4, 12.0, 2]),            # barrel
        box("gunmetal", [7.35, 10.95, -14], [8.65, 12.25, -12.4]),       # slant muzzle brake
        box("dark", [7.75, 11.35, -14.05], [8.25, 11.85, -13.6]),        # bore
        box("gunmetal", [7.45, 11.1, -11.6], [8.55, 13.0, -10.4]),       # front sight block
        box("gunmetal", [7.85, 13.0, -11.2], [8.15, 14.6, -10.8]),       # front sight post
        box("gunmetal", [7.15, 12.6, -11.5], [7.45, 14.9, -10.5]),       # sight hood ears
        box("gunmetal", [8.55, 12.6, -11.5], [8.85, 14.9, -10.5]),
        box("gunmetal", [7.4, 11.0, -6.2], [8.6, 13.2, -4.6]),           # gas block
        box("gunmetal", [7.5, 12.3, -4.6], [8.5, 13.3, -2.4]),           # gas tube
        box("wood", [7.1, 12.2, -2.6], [8.9, 13.7, 3.2]),                # upper handguard
        box("wood", [6.9, 9.7, -3.2], [9.1, 12.2, 4.0]),                 # lower handguard
        box("dark", [6.85, 10.3, -2.2], [9.15, 10.6, 3.0]),               # finger groove
        box("gunmetal", [6.9, 9.4, 4.0], [9.1, 13.0, 17.2]),              # receiver
        box("gunmetal", [7.0, 13.0, 4.6], [9.0, 13.6, 17.0]),             # dust cover
        box("gunmetal", [7.4, 13.6, 4.6], [8.6, 13.9, 16.6]),
        box("gunmetal", [7.4, 13.0, 2.8], [8.6, 14.2, 4.8]),              # rear sight leaf
        box("gunmetal", [9.1, 11.4, 8.6], [9.3, 12.2, 15.2]),             # selector lever
        box("gunmetal", [7.5, 8.6, 9.0], [8.5, 9.0, 13.2]),               # trigger guard
        box("gunmetal", [7.55, 8.65, 9.0], [8.45, 9.4, 9.4]),
        box("steel", [7.7, 8.8, 11.0], [8.3, 9.4, 11.5]),                 # trigger
        box("wood", [7.1, 4.4, 13.0], [8.9, 9.4, 15.6], *GR),             # pistol grip
        box("wood", [7.1, 9.4, 17.2], [8.9, 12.8, 22.2]),                 # stock neck
        box("wood", [7.15, 8.6, 22.0], [8.85, 12.6, 29.0]),                # stock (model rotations only allow 22.5 steps)
        box("wood", [7.15, 7.4, 25.5], [8.85, 8.6, 29.0]),                 # heel drop
        box("gunmetal", [7.1, 7.2, 29.0], [8.9, 12.7, 29.6]),              # butt plate
    ],
    "bolt": [
        box("dark", [9.05, 11.9, 6.0], [9.15, 12.9, 12.4]),               # bolt carrier slot
        box("steel", [9.1, 12.0, 6.0], [10.3, 12.8, 7.2]),                # charging handle
    ],
    "mag": [  # curved "banana" magazine in three segments
        box("gunmetal", [7.2, 5.6, 7.0], [8.8, 9.6, 10.2]),
        box("gunmetal", [7.2, 2.2, 6.9], [8.8, 5.6, 10.1], "x", 22.5, list(seg2_top)),
        box("gunmetal", [7.2, *(seg2_top + d2 - [0, 3.4, 1.6])[1:]], [8.8, *(seg2_top + d2 + [0, 0.8, 1.5])[1:]], "x", 45, list(seg2_top + d2)),
        box("dark", [7.15, 6.2, 7.4], [8.85, 6.5, 9.8]),                  # rib
    ],
}
weapon("ak_rifle", rifle, grip=[8, 6.6, 14.8], hand_scale=0.4)

# ---------- butterfly knife (1 px = 1 cm), pivot at z=0.7 ----------
knife = {
    "blade": [
        box("blade", [7.75, 7.8, -11], [8.25, 9.8, 0.4]),
        box("blade", [7.85, 8.6, -12.2], [8.15, 9.8, -11]),               # tip
        box("steel", [7.88, 7.55, -10.5], [8.12, 7.8, -0.5]),             # bevelled edge
        box("gunmetal", [7.7, 7.6, 0.2], [8.3, 9.9, 1.4]),                # tang
        box("steel", [6.75, 8.5, 0.4], [9.25, 9.1, 1.0]),                 # pivot pins
    ],
    "handle_a": [box("handle", [8.3, 7.5, 0.5], [9.1, 9.9, 12]), box("dark", [8.28, 8.1, 2.2], [9.12, 9.3, 10.6])],
    "handle_b": [box("handle", [6.9, 7.5, 0.5], [7.7, 9.9, 12]), box("dark", [6.88, 8.1, 2.2], [7.72, 9.3, 10.6]),
                 box("steel", [7.5, 7.2, 10.8], [8.5, 7.55, 12.6])],      # latch
}
weapon("butterfly_knife", knife, grip=[8, 8.7, 7], hand_scale=0.2, hand_rot=(90, 0, 0))
print("pistol sight line y=13.85, rifle y=14.4")
