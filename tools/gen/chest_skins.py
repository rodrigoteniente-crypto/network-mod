"""Chest skins for NETWORK: 64x64 textures in the vanilla chest layout (single, left, right), all faces painted the same
way up and down (the chest textures are stored upside down), drawn from code: no picture is copied."""
import random, sys
from PIL import Image

OUT = sys.argv[1]

def faces(double):
    w = 15 if double else 14
    lw = 1 if double else 2
    f = []
    # (x0, y0, width, height, kind) kind: 'end' (short side), 'long' (long side/top/bottom), 'lock'
    for (v0, h) in ((0, 5), (19, 10)):
        d = 14
        f.append((d, v0, w, d, 'long'))            # top/bottom of the box (as the game lays them out)
        f.append((d + w, v0, w, d, 'long'))
        f.append((0, v0 + d, d, h, 'end'))
        f.append((d, v0 + d, w, h, 'long'))
        f.append((d + w, v0 + d, d, h, 'end'))
        f.append((d + w + d, v0 + d, w, h, 'long'))
    # the lock
    f += [(1, 0, lw, 1, 'lock'), (1 + lw, 0, lw, 1, 'lock'), (0, 1, 1, 4, 'lock'), (1, 1, lw, 4, 'lock'), (1 + lw, 1, 1, 4, 'lock'), (2 + lw, 1, lw, 4, 'lock')]
    return f

def noise(seed):
    r = random.Random(seed)
    return lambda: r.random()

def paint(name, double):
    img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    px = img.load()
    rnd = random.Random(sum(map(ord, name)))
    for (x0, y0, w, h, kind) in faces(double):
        for y in range(h):
            for x in range(w):
                edge_v = y == 0 or y == h - 1
                edge_u = (x == 0 or x == w - 1) and not (double and kind == 'long')   # a double's long faces run on into the other half
                c = pixel(name, kind, x, y, w, h, edge_u or edge_v, rnd, x0 + x, y0 + y)
                px[x0 + x, y0 + y] = c
    return img

def clamp(v): return max(0, min(255, int(v)))
def rgb(h, k=0):
    return (clamp((h >> 16 & 255) + k), clamp((h >> 8 & 255) + k), clamp((h & 255) + k), 255)

def pixel(name, kind, x, y, w, h, edge, rnd, gx, gy):
    n = rnd.random()
    mid = abs(y - (h - 1) / 2) < 1.01   # the middle row(s): the same both ways up
    if name == 'pintado':   # light planks: they take any colour well
        if kind == 'lock': return rgb(0xE6E6E6, int(n * 10))
        if edge: return rgb(0x8E8E8E, int(n * 8))
        return rgb(0xD9D9D9 if (gy // 3) % 2 else 0xCDCDCD, int(n * 10) - 5) if gy % 3 else rgb(0xB3B3B3)
    if name == 'carbono':
        if kind == 'lock': return rgb(0xE00000, int(n * 12))
        if edge: return rgb(0x0E0E0E)
        t = ((gx // 2) + (gy // 2)) % 2
        base = 0x2A2A2A if t else 0x1C1C1C
        return rgb(base, 10 if (gx + gy) % 2 == 0 and t else 0)
    if name == 'metal':
        if kind == 'lock': return rgb(0x2B2B2B)
        if edge: return rgb(0x4A4F55)
        if w >= 8 and h >= 6 and (x in (1, w - 2)) and (y in (1, h - 2)): return rgb(0xD0D5DB)   # rivets
        return rgb(0x8D939A, int(n * 14) - 7 + (6 if gy % 2 else 0))
    if name == 'neon':
        if kind == 'lock': return rgb(0x00E5FF)
        if edge: return rgb(0x00E5FF)
        if x == 1 or y == 1 or x == w - 2 or y == h - 2: return rgb(0x006F7A)
        return rgb(0x14141A if (gx % 4 == 0 or gy % 4 == 0) else 0x0B0B0F)
    if name == 'rodsquare':
        if kind == 'lock': return rgb(0xE00000)
        if edge: return rgb(0x111111)
        if kind != 'lock' and h <= 10 and mid: return rgb(0xE00000)   # a red band round its middle
        if h == 14 and kind == 'long' and 4 <= x <= w - 5 and 4 <= y <= 9 and (x in (4, w - 5) or y in (4, 9)): return rgb(0xE00000)   # a red square on top
        return rgb(0xF2F4F4, int(n * 8) - 4)
    if name == 'marmol':
        if kind == 'lock': return rgb(0x1C1C1C)
        if edge: return rgb(0xC9C9C4)
        vein = (gx * 3 + gy * 5 + int(n * 3)) % 17 == 0 or (gx * 7 - gy * 2) % 23 == 0
        return rgb(0x9E9E98 if vein else 0xEAEAE6, int(n * 6) - 3)
    if name == 'camuflaje':
        if kind == 'lock': return rgb(0x1C1C1C)
        if edge: return rgb(0x2B3019)
        v = (((gx * 37) ^ (gy * 61)) >> 3) % 4 if False else int(((gx // 3) * 7 + (gy // 3) * 13 + (gx // 5) * 3 + (gy // 4) * 5) % 4)
        return rgb([0x4B5A2E, 0x6B7A3E, 0x3A3F26, 0x7A6A45][v], int(n * 8) - 4)
    raise ValueError(name)

for name in ['pintado', 'carbono', 'metal', 'neon', 'rodsquare', 'marmol', 'camuflaje']:
    paint(name, False).save(f'{OUT}/{name}.png')
    paint(name, True).save(f'{OUT}/{name}_left.png')
    paint(name, True).save(f'{OUT}/{name}_right.png')
print('ok')
