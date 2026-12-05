# Vanilla buttons and sliders in NETWORK colours: same shape and bevel as Minecraft's (so they read as the same
# buttons), dark grey instead of light grey, and a red outline instead of white when highlighted.
# usage: python3 recolor_buttons.py <vanilla widget sprite dir> <out dir>
import os, shutil, sys
from PIL import Image

src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
NAMES = ['button', 'button_highlighted', 'button_disabled', 'slider', 'slider_highlighted', 'slider_handle', 'slider_handle_highlighted']

def mapc(g, hi):
    if g < 20: return (0, 0, 0)
    if g < 60: return (14, 14, 14)                                   # disabled fill
    if g < 100: return (16 + (g - 86) // 3,) * 3 if not hi else (22 + (g - 86) // 3,) * 3   # bottom/right shade
    if g < 140: base = 40 if hi else 28; v = max(0, base + (g - 111) // 3); return (v, v, v)   # fill, with vanilla's grain
    if g < 220: return (84, 84, 84) if hi else (60, 60, 60)          # top/left bevel
    return (255, 31, 61)                                             # highlight outline: NETWORK red

for n in NAMES:
    p = os.path.join(src, n + '.png')
    if not os.path.exists(p): print('missing', n); continue
    im = Image.open(p).convert('RGBA')
    hi = 'highlighted' in n
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = px[x, y]
            if a == 0: continue
            v = (r + g + b) // 3
            px[x, y] = mapc(v, hi) + (a,)
    im.save(os.path.join(out, n + '.png'))
    if os.path.exists(p + '.mcmeta'): shutil.copy(p + '.mcmeta', os.path.join(out, n + '.png.mcmeta'))
    print('ok', n, im.size)
