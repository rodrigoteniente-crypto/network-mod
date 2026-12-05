# Recolours vanilla's crafting GUI (crafting table, inventory, recipe book) into the NETWORK palette:
# grey bevels become near-black panels, outlines become the dark line colour, coloured bits go red.
import sys, os, shutil, colorsys
from PIL import Image
src, dst = sys.argv[1], sys.argv[2]
GREYS = [(0, 46), (55, 0), (85, 10), (139, 7), (198, 20), (255, 58)]   # vanilla grey -> new grey

def grey(l):
    for (a, x), (b, y) in zip(GREYS, GREYS[1:]):
        if a <= l <= b:
            t = (l - a) / (b - a) if b > a else 0
            return round(x + (y - x) * t)
    return 20

def px(p):
    r, g, b, a = p
    if a == 0:
        return p
    mx, mn = max(r, g, b), min(r, g, b)
    if mx - mn < 24:   # grey: keep the bevel structure, darker
        v = grey(round(0.3 * r + 0.59 * g + 0.11 * b))
        return (v, v, v, a)
    h, l, s = colorsys.rgb_to_hls(r / 255, g / 255, b / 255)
    l = max(0.12, min(0.62, l * 0.95))
    rr, gg, bb = colorsys.hls_to_rgb(0.97, l, min(1, s + 0.2))   # every colour becomes the NETWORK red
    return (round(rr * 255), round(gg * 255), round(bb * 255), a)

n = 0
for root, _, files in os.walk(src):
    for f in files:
        sp = os.path.join(root, f)
        rel = os.path.relpath(sp, src)
        dp = os.path.join(dst, rel)
        os.makedirs(os.path.dirname(dp), exist_ok=True)
        if f.endswith('.png'):
            im = Image.open(sp).convert('RGBA')
            im.putdata([px(p) for p in im.getdata()])
            im.save(dp)
            n += 1
        elif f.endswith('.mcmeta'):
            shutil.copy(sp, dp)
print('recoloured', n)
