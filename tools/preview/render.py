"""Offline preview of the lobby: voxel ray-caster with Minecraft-like block light.
Usage: java StationPlan > station.txt ; python3 render.py station.txt outdir [--train]
"""
import sys, os, re
import numpy as np
from PIL import Image, ImageDraw, ImageFont

OZ, FLOOR = 4000, 64
FOG, SKY = 70.0, (0, 0, 0)
COL = {  # approximate average texture colors
    "polished_deepslate": (72, 72, 74), "deepslate_tiles": (54, 54, 56), "white_concrete": (207, 213, 214),
    "gravel": (131, 127, 126), "smooth_quartz": (235, 229, 222), "smooth_quartz_slab": (235, 229, 222),
    "polished_andesite": (132, 135, 134), "smooth_stone": (159, 159, 159), "spruce_planks": (115, 85, 49),
    "rail": (125, 110, 90), "yellow_concrete": (241, 175, 21), "sea_lantern": (172, 199, 190),
    "lime_concrete": (94, 169, 24), "black_concrete": (8, 10, 15), "red_concrete": (142, 33, 33),
    "spruce_stairs": (115, 85, 49), "redstone_lamp": (200, 120, 60), "dark_oak_slab": (67, 43, 20),
    "dark_oak_planks": (67, 43, 20), "glass_pane": (200, 220, 225), "polished_blackstone_wall": (53, 49, 57),
    "lantern": (230, 170, 80), "potted_fern": (90, 120, 60), "cauldron": (60, 60, 64), "iron_block": (220, 220, 220),
    "flowering_azalea": (110, 140, 60), "azalea_leaves": (95, 125, 45), "purple_concrete": (100, 32, 156),
    "orange_stained_glass": (230, 130, 40), "ochre_froglight": (250, 230, 170), "light_blue_stained_glass": (100, 160, 220),
    "cyan_concrete": (21, 119, 136), "light_gray_concrete": (125, 125, 115), "gray_stained_glass": (70, 70, 70),
    "redstone_block": (175, 24, 5), "bricks": (150, 97, 83), "light_gray_terracotta": (135, 107, 98),
    "smooth_stone_slab": (159, 159, 159), "glass": (150, 170, 180), "moss_block": (89, 109, 45), "polished_deepslate_stairs": (72, 72, 74), "gray_concrete": (54, 57, 61), "black_stained_glass": (25, 25, 30),
    "smooth_quartz_stairs": (235, 229, 222), "diorite_wall": (190, 190, 192),
}
EMIT = {"sea_lantern": 15, "ochre_froglight": 15, "redstone_lamp": 15, "lantern": 15, "light": 15}
CLEAR = {"air", "light"}            # not drawn, light passes
SEE = {"glass_pane", "rail", "potted_fern", "lantern", "polished_blackstone_wall", "flowering_azalea", "cauldron", "orange_stained_glass",
       "light_blue_stained_glass", "gray_stained_glass", "azalea_leaves", "spruce_stairs", "glass", "black_stained_glass", "smooth_quartz_stairs", "diorite_wall", "smooth_quartz_slab", "dark_oak_slab"}  # drawn, light passes


def load(path, x0=-40, x1=40, y0=58, y1=78, z0=OZ - 16, z1=OZ + 16):
    names = ["air"]; idx = {"air": 0}
    shape = (x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1)
    vol = np.zeros(shape, np.int16)
    for line in open(path):
        x, y, z, st = line.split()
        x, y, z = int(x), int(y), int(z)
        if not (x0 <= x <= x1 and y0 <= y <= y1 and z0 <= z <= z1): continue
        n = re.sub(r"\[.*", "", st.split(":")[1])
        if n not in idx: idx[n] = len(names); names.append(n)
        vol[x - x0, y - y0, z - z0] = idx[n]
    return vol, names, (x0, y0, z0)


def add_train(vol, names, org):
    def put(n, xs, y, zs):
        if n not in names: names.append(n)
        i = names.index(n)
        for x in xs:
            for z in zs: vol[x - org[0], y - org[1], z - org[2]] = i
    stripes = ["lime_concrete", "red_concrete", "yellow_concrete"]
    for c in range(3):
        xs = range(-20 + c * 14, -20 + c * 14 + 13)
        zs = range(OZ + 8, OZ + 11)
        put("black_concrete", xs, FLOOR - 1, zs); put("white_concrete", xs, FLOOR, zs)
        put(stripes[c], xs, FLOOR + 1, zs); put("gray_stained_glass", xs, FLOOR + 2, zs); put("light_gray_concrete", xs, FLOOR + 3, zs)


def lightmap(vol, names):
    emit = np.zeros(vol.shape, np.int8)
    opaque = np.ones(vol.shape, bool)
    for i, n in enumerate(names):
        m = vol == i
        if n in EMIT: emit[m] = EMIT[n]
        if n in CLEAR or n in SEE or n in EMIT: opaque[m] = False
    L = emit.copy()
    for _ in range(15):  # flood fill, -1 per step, blocked by opaque
        nb = np.zeros_like(L)
        for ax in range(3):
            for sh in (1, -1):
                nb = np.maximum(nb, np.roll(L, sh, axis=ax))
        L = np.where(opaque, emit, np.maximum(L, nb - 1)).astype(np.int8)
    return L


def cast(vol, names, L, org, eye, dirs, maxsteps=160, skip_above=None):
    """Vectorized voxel DDA. dirs: (N,3). Returns color (N,3)."""
    N = dirs.shape[0]
    pos = np.tile(np.array(eye, float), (N, 1))
    cell = np.floor(pos).astype(int)
    step = np.sign(dirs).astype(int); step[step == 0] = 1
    with np.errstate(divide="ignore"):
        tdelta = np.abs(1 / dirs)
    nxt = np.where(dirs > 0, cell + 1 - pos, pos - cell)
    tmax = np.where(dirs != 0, nxt * tdelta, np.inf)
    alive = np.ones(N, bool)
    out = np.zeros((N, 3)); trans = np.ones(N)  # transmittance for see-through blocks
    face = np.zeros(N, int); t = np.zeros(N)
    shp = np.array(vol.shape); o = np.array(org)
    lut = np.array([COL.get(n, (255, 0, 255)) for n in names], float)
    emitv = np.array([1 if n in EMIT else 0 for n in names])
    clear = np.array([n in CLEAR for n in names]); see = np.array([n in SEE for n in names])
    shade = np.array([0.8, 1.0, 0.6])  # x faces, y faces (top), z faces
    for _ in range(maxsteps):
        if not alive.any(): break
        a = np.argmin(tmax, axis=1)
        r = np.arange(N)
        prev = cell.copy()
        cell[alive, a[alive]] += step[alive, a[alive]]
        t[alive] = tmax[alive, a[alive]]
        tmax[alive, a[alive]] += tdelta[alive, a[alive]]
        face[alive] = a[alive]
        lc = cell - o
        inb = np.all((lc >= 0) & (lc < shp), axis=1)
        alive &= inb
        ids = np.zeros(N, int)
        ids[alive] = vol[lc[alive, 0], lc[alive, 1], lc[alive, 2]]
        if skip_above is not None: ids[alive & (cell[:, 1] > skip_above)] = 0
        hit = alive & ~clear[ids]
        if hit.any():
            lp = np.clip(prev - o, 0, shp - 1)
            lv = L[lp[:, 0], lp[:, 1], lp[:, 2]].astype(float)
            bright = np.where(emitv[ids] == 1, 1.15, 0.08 + 0.92 * (lv / 15) ** 1.4) * shade[face]
            fog = np.exp(-t / FOG)
            c = lut[ids] * bright[:, None] * fog[:, None]
            k = np.where(see[ids], 0.55, 1.0)
            out[hit] += (c * (trans * k)[:, None])[hit]
            trans[hit] *= (1 - k[hit])
            alive &= ~(hit & (trans < 0.05))
    sky = np.array(SKY, float) * (0.6 + 0.4 * np.clip(dirs[:, 1] * 3, 0, 1))[:, None] if np.any(SKY) else 0
    out += trans[:, None] * sky
    return np.clip(out, 0, 255)


def persp(vol, names, L, org, eye, yaw, pitch, w=960, h=540, fov=75, **kw):
    yr, pr = np.radians(yaw), np.radians(pitch)
    fwd = np.array([-np.sin(yr) * np.cos(pr), -np.sin(pr), np.cos(yr) * np.cos(pr)])
    right = np.array([-np.cos(yr), 0, -np.sin(yr)]) * -1
    right = np.cross(fwd, [0, 1, 0]); right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    f = np.tan(np.radians(fov) / 2)
    xs = (np.arange(w) + 0.5) / w * 2 - 1; ys = 1 - (np.arange(h) + 0.5) / h * 2
    X, Y = np.meshgrid(xs * f * w / h, ys * f)
    d = fwd[None, None] + X[..., None] * right + Y[..., None] * up
    d = d.reshape(-1, 3); d /= np.linalg.norm(d, axis=1, keepdims=True)
    img = cast(vol, names, L, org, eye, d, **kw).reshape(h, w, 3)
    return Image.fromarray(img.astype(np.uint8))


def ortho_iso(vol, names, L, org, w=1100, h=760, skip_above=None):
    d = np.array([1.0, -1.1, 1.0]); d /= np.linalg.norm(d)
    right = np.cross(d, [0, 1, 0]); right /= np.linalg.norm(right); up = np.cross(right, d)
    scale = 0.085
    xs = (np.arange(w) - w / 2) * scale; ys = (h / 2 - np.arange(h)) * scale
    X, Y = np.meshgrid(xs, ys)
    center = np.array([0.0, FLOOR, OZ + 0.0])
    origins = center - d * 60 + X[..., None] * right * 1 + Y[..., None] * up
    origins = origins.reshape(-1, 3)
    # cast each ray from its own origin: reuse cast by shifting through eye per-ray
    N = origins.shape[0]
    dirs = np.tile(d, (N, 1))
    return cast_multi(vol, names, L, org, origins, dirs, skip_above).reshape(h, w, 3)


def cast_multi(vol, names, L, org, origins, dirs, skip_above):
    # same as cast() but each ray has its own origin
    global_cast = cast.__code__
    N = origins.shape[0]
    res = np.zeros((N, 3))
    # group trick: run cast with eye=0 then offset — simplest is to inline
    pos = origins.copy()
    cell = np.floor(pos).astype(int)
    step = np.sign(dirs).astype(int); step[step == 0] = 1
    with np.errstate(divide="ignore"):
        tdelta = np.abs(1 / dirs)
    nxt = np.where(dirs > 0, cell + 1 - pos, pos - cell)
    tmax = np.where(dirs != 0, nxt * tdelta, np.inf)
    alive = np.ones(N, bool); trans = np.ones(N); face = np.zeros(N, int)
    shp = np.array(vol.shape); o = np.array(org)
    lut = np.array([COL.get(n, (255, 0, 255)) for n in names], float)
    emitv = np.array([1 if n in EMIT else 0 for n in names])
    clear = np.array([n in CLEAR for n in names]); see = np.array([n in SEE for n in names])
    shade = np.array([0.75, 1.0, 0.55])
    for _ in range(400):
        if not alive.any(): break
        a = np.argmin(tmax, axis=1)
        prev = cell.copy()
        cell[alive, a[alive]] += step[alive, a[alive]]
        tmax[alive, a[alive]] += tdelta[alive, a[alive]]
        face[alive] = a[alive]
        lc = cell - o
        inb = np.all((lc >= 0) & (lc < shp), axis=1)
        ids = np.zeros(N, int)
        ids[inb] = vol[lc[inb, 0], lc[inb, 1], lc[inb, 2]]
        if skip_above is not None: ids[cell[:, 1] > skip_above] = 0
        hit = alive & inb & ~clear[ids]
        if hit.any():
            lp = np.clip(prev - o, 0, shp - 1)
            lv = L[lp[:, 0], lp[:, 1], lp[:, 2]].astype(float)
            bright = np.where(emitv[ids] == 1, 1.15, 0.25 + 0.75 * (lv / 15)) * shade[face]
            c = lut[ids] * bright[:, None]
            k = np.where(see[ids], 0.55, 1.0)
            res[hit] += (c * (trans * k)[:, None])[hit]
            trans[hit] *= (1 - k[hit])
            alive &= ~(hit & (trans < 0.05))
        alive &= cell[:, 1] > o[1] - 1
    res += (trans[:, None] * np.array([10, 10, 14]))
    return np.clip(res, 0, 255)


def topdown(vol, names, org, skip_above, px=10):
    lut = np.array([COL.get(n, (255, 0, 255)) for n in names], float)
    clear = np.array([n in CLEAR for n in names])
    v = vol[:, : skip_above - org[1] + 1, :]
    X, Y, Z = v.shape
    img = np.zeros((Z, X, 3))
    for yy in range(Y):
        layer = v[:, yy, :]
        m = ~clear[layer]
        img[m.T] = lut[layer.T][m.T] * (0.55 + 0.45 * yy / Y)
    im = Image.fromarray(img.astype(np.uint8)).resize((X * px, Z * px), Image.NEAREST)
    return im


def label(im, text):
    d = ImageDraw.Draw(im)
    try: f = ImageFont.truetype("DejaVuSans-Bold.ttf", 18)
    except Exception: f = ImageFont.load_default()
    d.rectangle([0, 0, im.width, 30], fill=(7, 7, 7))
    d.text((10, 5), text, fill=(216, 200, 168), font=f)
    return im


if __name__ == "__main__":
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    vol, names, org = load(src)
    if "--train" in sys.argv: add_train(vol, names, org)
    L = lightmap(vol, names)
    eye = FLOOR + 1.62
    shots = [
        ("1_llegada.png", "Llegada: bajás del tren, mirando las cabinas", (0.5, eye, OZ + 4.5), 180, 4),
        ("2_anden.png", "Andén a lo largo (desde el extremo este)", (29.5, eye, OZ + 2.5), 90, 4),
        ("3_tren.png", "Desde las cabinas hacia el tren", (-4.5, eye, OZ - 4.5), 0, 4),
        ("4_cabina.png", "Cabina MUNDO de cerca", (-16.5, eye, OZ + 4.0), 180, 8),
    ]
    for fn, title, e, yaw, pitch in shots:
        label(persp(vol, names, L, org, e, yaw, pitch), title).save(os.path.join(out, fn))
    iso = Image.fromarray(ortho_iso(vol, names, L, org, skip_above=FLOOR + 5).astype(np.uint8))
    label(iso, "Vista isométrica sin techo").save(os.path.join(out, "5_iso.png"))
    label(topdown(vol, names, org, FLOOR + 7), "Plano desde arriba").save(os.path.join(out, "6_plano.png"))
    print("ok", names)
