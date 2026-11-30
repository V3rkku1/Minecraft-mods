"""Generates the Casino mod's textures. Run: python3 casino/textures.py"""
import math, os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), 'src/main/resources/assets/casino/textures')
for d in ('gui', 'block', 'item'): os.makedirs(os.path.join(ROOT, d), exist_ok=True)


def save(img, path): img.save(os.path.join(ROOT, path))


def shade(c, f): return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (c[3] if len(c) > 3 else 255,)


# ---------- reel symbols, 64x64 each: cherry, lemon, bell, BAR, seven, diamond ----------
S = 64
sym = Image.new('RGBA', (S * 6, S), (0, 0, 0, 0))


def cell(i):
    im = Image.new('RGBA', (S * 4, S * 4), (0, 0, 0, 0))  # drawn 4x then downscaled for smooth edges
    return im, ImageDraw.Draw(im)


def put(i, im): sym.alpha_composite(im.resize((S, S), Image.LANCZOS), (i * S, 0))


def ball(d, cx, cy, r, col):
    d.ellipse((cx - r - 6, cy - r - 6, cx + r + 6, cy + r + 6), fill=(40, 0, 0, 255))
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=col)
    d.ellipse((cx - r * 0.55, cy - r * 0.6, cx - r * 0.05, cy - r * 0.15), fill=shade(col, 1.6))


# cherry
im, d = cell(0)
d.line((95, 175, 150, 50), fill=(30, 80, 20, 255), width=14)
d.line((170, 170, 150, 50), fill=(30, 80, 20, 255), width=14)
d.ellipse((140, 30, 215, 75), fill=(60, 160, 40, 255))
ball(d, 90, 185, 52, (220, 20, 40, 255))
ball(d, 175, 180, 52, (235, 30, 50, 255))
put(0, im)
# lemon
im, d = cell(1)
d.ellipse((24, 54, 232, 206), fill=(90, 70, 0, 255))
d.ellipse((34, 64, 222, 196), fill=(255, 220, 40, 255))
d.ellipse((60, 80, 140, 120), fill=(255, 245, 150, 255))
d.polygon([(20, 130), (40, 110), (40, 150)], fill=(255, 220, 40, 255))
d.polygon([(236, 130), (216, 110), (216, 150)], fill=(255, 220, 40, 255))
put(1, im)
# bell
im, d = cell(2)
d.ellipse((112, 18, 144, 50), fill=(150, 100, 0, 255))
d.polygon([(128, 36), (70, 80), (55, 190), (30, 210), (226, 210), (201, 190), (186, 80)], fill=(120, 80, 0, 255))
d.polygon([(128, 46), (78, 86), (64, 186), (42, 202), (214, 202), (192, 186), (178, 86)], fill=(255, 200, 30, 255))
d.polygon([(100, 80), (88, 180), (110, 180), (116, 86)], fill=(255, 240, 160, 255))
d.ellipse((104, 196, 152, 240), fill=(150, 100, 0, 255))
put(2, im)
# BAR
im, d = cell(3)
d.rounded_rectangle((14, 70, 242, 186), 24, fill=(10, 10, 10, 255))
d.rounded_rectangle((24, 80, 232, 176), 18, fill=(250, 250, 250, 255))
try:
    f = ImageFont.truetype('DejaVuSans-Bold.ttf', 84)
except OSError:
    f = ImageFont.load_default()
d.text((128, 128), 'BAR', font=f, fill=(10, 10, 10, 255), anchor='mm')
put(3, im)
# seven
im, d = cell(4)
try:
    f = ImageFont.truetype('DejaVuSans-Bold.ttf', 230)
except OSError:
    f = ImageFont.load_default()
for ox, oy in [(-8, 0), (8, 0), (0, -8), (0, 8), (6, 6), (-6, -6), (6, -6), (-6, 6)]:
    d.text((128 + ox, 132 + oy), '7', font=f, fill=(255, 210, 0, 255), anchor='mm')
d.text((128, 132), '7', font=f, fill=(225, 15, 30, 255), anchor='mm')
put(4, im)
# diamond gem
im, d = cell(5)
pts = [(128, 230), (20, 95), (64, 40), (192, 40), (236, 95)]
d.polygon(pts, fill=(0, 90, 140, 255))
d.polygon([(128, 218), (36, 98), (72, 52), (184, 52), (220, 98)], fill=(60, 220, 255, 255))
d.polygon([(72, 52), (100, 98), (36, 98)], fill=(170, 245, 255, 255))
d.polygon([(184, 52), (156, 98), (220, 98)], fill=(30, 170, 220, 255))
d.polygon([(100, 98), (156, 98), (128, 218)], fill=(120, 235, 255, 255))
d.polygon([(100, 98), (128, 52), (156, 98)], fill=(220, 255, 255, 255))
put(5, im)
save(sym, 'gui/symbols.png')

# ---------- blocks ----------
def noise(img, amt, seed):
    import random
    r = random.Random(seed)
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            c = px[x, y]
            if c[3]: px[x, y] = shade(c, 1 + (r.random() - 0.5) * amt)
    return img


PURPLE, GOLD, DARK = (90, 20, 120, 255), (240, 190, 40, 255), (25, 10, 35, 255)

# cabinet lower front: purple with gold trim, coin tray, red buttons
im = Image.new('RGBA', (16, 16), PURPLE); d = ImageDraw.Draw(im)
d.rectangle((0, 0, 15, 15), outline=GOLD)
d.rectangle((2, 2, 13, 4), fill=(20, 20, 20, 255))
for x in (3, 7, 11): d.rectangle((x, 2, x + 1, 3), fill=(230, 30, 30, 255) if x != 7 else (40, 200, 60, 255))
d.rectangle((3, 9, 12, 12), fill=(30, 30, 30, 255)); d.line((3, 9, 12, 9), fill=(200, 200, 200, 255))
d.rectangle((6, 6, 9, 7), fill=GOLD)
save(noise(im, 0.12, 1), 'block/slot_front.png')
# screen: 3 reels with 7s, lights
im = Image.new('RGBA', (16, 16), DARK); d = ImageDraw.Draw(im)
d.rectangle((0, 0, 15, 15), outline=GOLD)
for i, x in enumerate((2, 6, 10)):
    d.rectangle((x, 4, x + 3, 11), fill=(245, 245, 245, 255))
    d.line((x + 1, 6, x + 2, 6), fill=(220, 20, 30, 255)); d.point((x + 2, 7), fill=(220, 20, 30, 255)); d.point((x + 1, 8), fill=(220, 20, 30, 255)); d.point((x + 1, 9), fill=(220, 20, 30, 255))
for x in range(1, 15, 2):
    d.point((x, 1), fill=(255, 240, 120, 255)); d.point((x + 1, 14), fill=(255, 80, 200, 255))
d.line((1, 8, 14, 8), fill=(255, 40, 40, 160))
save(im, 'block/slot_screen.png')
# side and top
im = Image.new('RGBA', (16, 16), PURPLE); d = ImageDraw.Draw(im)
d.rectangle((0, 0, 15, 15), outline=GOLD); d.line((0, 7, 15, 7), fill=shade(GOLD, 0.8))
save(noise(im, 0.12, 2), 'block/slot_side.png')
im = Image.new('RGBA', (16, 16), DARK); d = ImageDraw.Draw(im); d.rectangle((0, 0, 15, 15), outline=GOLD)
save(im, 'block/slot_top.png')
# topper sign: "777" neon on black
im = Image.new('RGBA', (16, 16), (10, 10, 10, 255)); d = ImageDraw.Draw(im)
d.rectangle((0, 0, 15, 15), outline=(255, 60, 200, 255))
for x in (2, 7, 12):
    d.line((x - 1, 5, x + 1, 5), fill=(255, 230, 60, 255)); d.line((x + 1, 5, x - 1, 10), fill=(255, 230, 60, 255))
save(im, 'block/slot_topper.png')

# table tops (32x32): felt + edges
def felt(col):
    im = Image.new('RGBA', (32, 32), col)
    noise(im, 0.08, 3)
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 31, 31), outline=(90, 50, 20, 255)); d.rectangle((1, 1, 30, 30), outline=(120, 70, 30, 255))
    return im, d


GREEN = (20, 110, 50, 255)
im, d = felt(GREEN)
cx, cy, R = 11, 16, 9  # wheel
for k in range(37):
    a0, a1 = 2 * math.pi * k / 37, 2 * math.pi * (k + 1) / 37
    colr = (30, 160, 60, 255) if k == 0 else (200, 20, 30, 255) if k % 2 else (20, 20, 20, 255)
    d.polygon([(cx, cy), (cx + R * math.cos(a0), cy + R * math.sin(a0)), (cx + R * math.cos(a1), cy + R * math.sin(a1))], fill=colr)
d.ellipse((cx - 4, cy - 4, cx + 4, cy + 4), fill=(120, 70, 30, 255)); d.ellipse((cx - 1, cy - 1, cx + 1, cy + 1), fill=GOLD)
d.ellipse((cx - R, cy - R, cx + R, cy + R), outline=GOLD)
for r in range(3):  # number grid
    for c in range(6):
        d.rectangle((22 + c, 6 + r * 7, 22 + c, 11 + r * 7), fill=(200, 20, 30, 255) if (r + c) % 2 else (20, 20, 20, 255))
d.line((21, 5, 21, 27), fill=(240, 240, 240, 255))
save(im, 'block/roulette_top.png')
im, d = felt((20, 100, 60, 255))
d.arc((2, -14, 29, 22), 20, 160, fill=GOLD)
for i, x in enumerate((7, 13, 19)):  # cards
    d.rectangle((x, 18, x + 4, 24), fill=(250, 250, 250, 255)); d.point((x + 1, 19), fill=(200, 20, 30, 255) if i % 2 else (10, 10, 10, 255))
for x, colr in ((8, (230, 30, 30, 255)), (15, (30, 60, 220, 255)), (22, (20, 20, 20, 255))):  # chips
    d.ellipse((x, 9, x + 3, 12), fill=colr, outline=(250, 250, 250, 255))
d.rectangle((24, 3, 28, 8), fill=(120, 30, 30, 255))  # shoe
save(im, 'block/blackjack_top.png')
im = Image.new('RGBA', (16, 16), (80, 45, 20, 255)); d = ImageDraw.Draw(im)
d.line((0, 0, 15, 0), fill=GOLD); d.line((0, 3, 15, 3), fill=(60, 30, 12, 255))
save(noise(im, 0.15, 4), 'block/table_side.png')

# ---------- item + icon ----------
im = Image.new('RGBA', (16, 16), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
d.rectangle((2, 1, 13, 14), fill=(40, 70, 140, 255), outline=(20, 30, 70, 255))
for y in range(3, 13, 3): d.line((3, y, 12, y), fill=(120, 160, 230, 255))
d.rectangle((5, 5, 10, 9), outline=(255, 210, 60, 255)); d.point((7, 7), fill=(255, 60, 200, 255))
save(im, 'item/casino_blueprint.png')
icon = Image.new('RGBA', (128, 128), (20, 5, 30, 255)); d = ImageDraw.Draw(icon)
d.rounded_rectangle((4, 4, 123, 123), 16, outline=GOLD, width=4)
icon.alpha_composite(sym.crop((4 * S, 0, 5 * S, S)).resize((96, 96), Image.LANCZOS), (16, 16))
icon.save(os.path.join(os.path.dirname(ROOT), 'icon.png'))
print('ok')
