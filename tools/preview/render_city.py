"""Night city preview: python3 render_city.py city.txt outdir"""
import sys, os, re, colorsys
import numpy as np
from PIL import Image
import render as R

OZ, G = 6000, 64
R.OZ, R.FLOOR, R.FOG, R.SKY = OZ, G, 260.0, (14, 18, 38)

def load(path, lim=192, y0=60, y1=200):
    x0, z0 = -lim, OZ - lim
    vol = np.zeros((2 * lim + 1, y1 - y0 + 1, 2 * lim + 1), np.int16)
    names, idx, screens = ["air"], {"air": 0}, []
    for line in open(path):
        if line.startswith("# screen"):
            screens.append(line.split()[2:]); continue
        x, y, z, st = line.split()
        x, y, z = int(x), int(y), int(z)
        if not (x0 <= x <= -x0 and y0 <= y <= y1 and z0 <= z <= OZ + lim): continue
        n = re.sub(r"\[.*", "", st.split(":")[1])
        if n not in idx: idx[n] = len(names); names.append(n)
        vol[x - x0, y - y0, z - z0] = idx[n]
    org = (x0, y0, z0)
    # screens: recolor their backing as emissive pixels with a static frame of the animation
    rng = np.random.default_rng(1)
    for sx, sy, sz, w, h, face, kind, rgb in screens:
        sx, sy, sz, w, h, kind, rgb = int(sx), int(sy), int(sz), int(w), int(h), int(kind), int(rgb)
        base = ((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255)
        for a in range(w):
            for b in range(h):
                if kind == 1: hue = (rng.integers(0, 6) / 6); c = tuple(int(v * 255) for v in colorsys.hsv_to_rgb(hue, 0.7, 1.0)) if (a // 3 + b // 2) % 3 else base
                elif kind == 0: hue = (a / w * 0.5 + b / h * 0.2) % 1; c = tuple(int(v * 255) for v in colorsys.hsv_to_rgb(hue, 0.8, 1.0))
                else: c = base if (a in (0, w - 1) or b in (0, h - 1) or (h // 3 <= b <= 2 * h // 3 and (a // 2) % 2 == 0)) else tuple(v // 5 for v in base)
                key = "scr_%d_%d_%d" % c
                if key not in R.COL: R.COL[key] = c; R.EMIT[key] = 12
                if key not in idx: idx[key] = len(names); names.append(key)
                if face in "SN": X, Y, Z = sx + a, sy + b, sz
                else: X, Y, Z = sz, sy + b, sx + a
                if x0 <= X <= -x0 and y0 <= Y <= y1 and z0 <= Z <= OZ + lim: vol[X - x0, Y - y0, Z - z0] = idx[key]
    return vol, names, org

if __name__ == "__main__":
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    vol, names, org = load(src)
    L = R.lightmap(vol, names)
    eye = G + 1.62
    shots = [
        ("1_llegada.png", "Salís del subte: el cruce y los destinos", (0.5, eye, OZ + 33.5), 180, -6),
        ("2_cruce.png", "En el cruce: MUNDO izquierda, PARCELAS derecha, PVP al fondo", (0.5, eye, OZ + 10.5), 180, -10),
        ("3_aerea.png", "Vista aérea de la ciudad", (-110.0, 150.0, OZ + 150.0), 215, 28),
        ("4_promenade.png", "Paseo hacia la arena PVP", (0.5, eye, OZ - 20.5), 180, -4),
    ]
    for fn, title, e, yaw, pitch in shots:
        im = R.persp(vol, names, L, org, e, yaw, pitch, w=800, h=450, fov=80, maxsteps=420)
        R.label(im, title).save(os.path.join(out, fn)); print(fn, flush=True)
