# Generates the boss skins (64x64 player layout) and item icons. Run: python3 bending/textures.py (needs Pillow).
from PIL import Image, ImageDraw
import os, random

ROOT = os.path.join(os.path.dirname(__file__), 'src/main/resources/assets/bending/textures')
os.makedirs(ROOT + '/entity', exist_ok=True)
os.makedirs(ROOT + '/item', exist_ok=True)


def faces(u, v, w, h, d):
    """UV rectangles of a model box: top, bottom, right, front, left, back."""
    return {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, h),
            'front': (u + d, v + d, w, h), 'left': (u + d + w, v + d, d, h), 'back': (u + 2 * d + w, v + d, w, h)}


def shade(c, f):
    return tuple(max(0, min(255, int(x * f))) for x in c[:3]) + (255,)


def fill(img, rect, col, noise=0.06, seed=0):
    rnd = random.Random(seed)
    x, y, w, h = rect
    for i in range(w):
        for j in range(h):
            img.putpixel((x + i, y + j), shade(col, 1 + rnd.uniform(-noise, noise)))


def box(img, uvbox, col, seed=0):
    for k, r in faces(*uvbox).items():
        fill(img, r, shade(col, 0.85 if k in ('bottom', 'back') else 1), seed=seed + hash(k) % 97)


def rows(img, uvbox, y0, y1, col, sides=('right', 'front', 'left', 'back')):
    """Paints rows y0..y1 (from the top of the box sides) in col."""
    f = faces(*uvbox)
    for k in sides:
        x, y, w, h = f[k]
        fill(img, (x, y + y0, w, min(y1, h) - y0), col, seed=y0 * 7 + len(k))


HEAD, BODY = (0, 0, 8, 8, 8), (16, 16, 8, 12, 4)
RARM, LARM, RLEG, LLEG = (40, 16, 4, 12, 4), (32, 48, 4, 12, 4), (0, 16, 4, 12, 4), (16, 48, 4, 12, 4)
HAT = (32, 0, 8, 8, 8)


def skin(name, s):
    img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    box(img, HEAD, s['skin'])
    hair = s.get('hair')
    if hair:  # top, back, sides above the ears, fringe
        fill(img, faces(*HEAD)['top'], hair)
        fill(img, faces(*HEAD)['back'], hair)
        rows(img, HEAD, 0, s.get('hair_len', 3), hair, ('right', 'left'))
        rows(img, HEAD, 0, 1, hair, ('front',))
    fx, fy, _, _ = faces(*HEAD)['front']
    for ex in (1, 5):  # eyes: white + iris
        img.putpixel((fx + ex, fy + 4), (240, 240, 240, 255))
        img.putpixel((fx + ex + 1, fy + 4), s['eyes'])
    for ex in (1, 2, 5, 6):  # brows
        img.putpixel((fx + ex, fy + 3), shade(hair or s['skin'], 0.6))
    img.putpixel((fx + 3, fy + 6), shade(s['skin'], 0.8))
    img.putpixel((fx + 4, fy + 6), shade(s['skin'], 0.8))
    box(img, BODY, s['robe'], 1)
    for a in (RARM, LARM):
        box(img, a, s['robe'], 2)
        rows(img, a, 9, 12, s['skin'])  # hands
        fill(img, faces(*a)['bottom'], s['skin'])
        rows(img, a, 8, 9, s['trim'])  # cuff
    for l in (RLEG, LLEG):
        box(img, l, s['pants'], 3)
        rows(img, l, 9, 12, s['boots'])
        fill(img, faces(*l)['bottom'], s['boots'])
    rows(img, BODY, 7, 8, s['trim'])  # belt
    bx, by, _, _ = faces(*BODY)['front']  # V collar trim down the chest
    for i in range(6):
        img.putpixel((bx + 3 - i // 2, by + i), s['trim'])
        img.putpixel((bx + 4 + i // 2, by + i), s['trim'])
    s.get('extra', lambda img: None)(img)
    img.save(f'{ROOT}/entity/{name}.png')


def queen(img):
    hx, hy, _, _ = faces(*HAT)['front']
    for x in range(8):  # silver tiara with a blue gem
        img.putpixel((hx + x, hy + 1), (210, 220, 235, 255))
    img.putpixel((hx + 3, hy), (60, 150, 255, 255)); img.putpixel((hx + 4, hy), (60, 150, 255, 255))
    for k in ('back', 'right', 'left'):  # long hair down the back of the head
        x, y, w, h = faces(*HAT)[k]
        fill(img, (x, y + 1, w, h - 1), (60, 35, 25, 255), seed=5)
    fill(img, faces(*BODY)['back'], (60, 35, 25, 255), seed=6)  # hair over the back
    rows(img, BODY, 0, 2, (235, 240, 250, 255))  # white fur collar


def lord(img):
    hx, hy, _, _ = faces(*HAT)['top']
    fill(img, (hx + 2, hy + 2, 4, 4), (25, 20, 20, 255))  # topknot
    fill(img, (hx + 3, hy + 3, 2, 2), (240, 190, 40, 255))  # gold flame crown piece
    x, y, _, _ = faces(*HAT)['front']
    img.putpixel((x + 3, y), (240, 190, 40, 255)); img.putpixel((x + 4, y), (240, 190, 40, 255))
    fx, fy, _, _ = faces(*HEAD)['front']  # sideburns
    for j in range(2, 6):
        img.putpixel((fx, fy + j), (25, 20, 20, 255)); img.putpixel((fx + 7, fy + j), (25, 20, 20, 255))
    x, y, w, h = faces(*BODY)['front']  # black chest plate
    fill(img, (x + 2, y + 1, 4, 5), (35, 25, 25, 255))


def monk(img):
    tx, ty, _, _ = faces(*HEAD)['top']  # blue tattoo line over the bald head down to the forehead
    for j in range(8):
        img.putpixel((tx + 3, ty + j), (60, 140, 230, 255)); img.putpixel((tx + 4, ty + j), (60, 140, 230, 255))
    fx, fy, _, _ = faces(*HEAD)['front']
    img.putpixel((fx + 3, fy), (60, 140, 230, 255)); img.putpixel((fx + 4, fy), (60, 140, 230, 255))
    img.putpixel((fx + 3, fy + 1), (60, 140, 230, 255)); img.putpixel((fx + 4, fy + 1), (60, 140, 230, 255))
    for x in range(1, 7):  # long white beard
        for y in range(6, 8):
            img.putpixel((fx + x, fy + y), (235, 235, 230, 255))
    bx, by, _, _ = faces(*BODY)['front']
    fill(img, (bx + 2, by, 4, 4), (235, 235, 230, 255))  # beard over the chest
    x, y, w, h = faces(*BODY)['front']  # yellow sash
    for i in range(8):
        img.putpixel((x + i, y + min(11, 4 + i)), (250, 200, 60, 255))


def king(img):
    hx, hy, _, _ = faces(*HAT)['front']
    for x in range(8):  # jade crown
        img.putpixel((hx + x, hy + 1), (70, 170, 90, 255))
    for x in (1, 3, 4, 6):
        img.putpixel((hx + x, hy), (70, 170, 90, 255))
    fx, fy, _, _ = faces(*HEAD)['front']
    for x in range(2, 6):  # short beard
        img.putpixel((fx + x, fy + 7), (30, 25, 20, 255))
    rows(img, BODY, 0, 2, (190, 160, 90, 255))  # tan shoulder trim


SKIN, TAN = (232, 190, 160), (200, 150, 110)
skin('water_queen', dict(skin=SKIN, hair=(60, 35, 25), hair_len=8, eyes=(40, 120, 230, 255), robe=(40, 95, 190), trim=(235, 240, 250, 255), pants=(25, 60, 130), boots=(220, 225, 235), extra=queen))
skin('earth_lord', dict(skin=TAN, hair=(30, 25, 20), eyes=(70, 120, 50, 255), robe=(60, 120, 55), trim=(190, 160, 90, 255), pants=(110, 90, 60), boots=(70, 50, 35), extra=king))
skin('fire_lord', dict(skin=SKIN, hair=(25, 20, 20), eyes=(240, 180, 40, 255), robe=(150, 25, 25), trim=(230, 170, 40, 255), pants=(40, 25, 25), boots=(25, 20, 20), extra=lord))
skin('air_monk', dict(skin=TAN, eyes=(120, 120, 130, 255), robe=(230, 130, 40), trim=(250, 200, 60, 255), pants=(200, 100, 30), boots=(120, 80, 50), extra=monk))


# ---- items ----
COL = {'water': (60, 150, 255), 'earth': (110, 200, 80), 'fire': (255, 100, 40), 'air': (225, 240, 255)}


def essence(name, c):
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for x in range(16):
        for y in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if d < 6.2:
                k = 1.5 - d / 6.2  # bright core, darker rim
                img.putpixel((x, y), shade(c, k) if d > 2 else (255, 255, 255, 255))
            elif d < 7.4:
                img.putpixel((x, y), shade(c, 0.9)[:3] + (110,))
    img.save(f'{ROOT}/item/{name}_essence.png')


def scroll(name, cols):
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rectangle((3, 2, 12, 13), fill=(236, 222, 180, 255))  # paper
    d.rectangle((2, 1, 13, 2), fill=(150, 100, 60, 255))  # top roller
    d.rectangle((2, 13, 13, 14), fill=(150, 100, 60, 255))  # bottom roller
    for i, c in enumerate(cols):  # element symbol: a dot per element
        x, y = (7, 7) if len(cols) == 1 else (5 + 4 * (i % 2), 5 + 4 * (i // 2))
        d.rectangle((x, y, x + 1 + (len(cols) == 1), y + 1 + (len(cols) == 1)), fill=c + (255,))
    d.rectangle((7, 11, 8, 15), fill=(200, 40, 40, 255))  # ribbon
    img.save(f'{ROOT}/item/{name}_scroll.png')


for n, c in COL.items():
    essence(n, c)
    scroll(n, [c])
scroll('avatar', list(COL.values()))
