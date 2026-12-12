package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.rodsquare.network.Ui.*;

/**
 * The admin's clothes bench for the torso. A garment is one picture: the torso and each arm unfolded, 56 x 16 of the
 * model's units (torso 0..24, right arm 24..40, left arm 40..56; each as the game lays a box out: its four sides in a
 * row under its top and bottom), at 6, 12 or 16 dots to the unit.
 *
 * It is not flat colour: every dot is cloth of its part's colour (body, each sleeve, cuffs and hem, collar), then, if
 * there are any, pictures that cover the whole garment, then shading that follows the body (darker to the sides and
 * under the arms, folds that deepen towards the waist, creases at the elbow, ribbing on cuffs and collar, the weave),
 * then the pictures put on a face (front, back, the outside of either sleeve), then the seams with their stitches, then
 * wear. Where there is no sleeve nothing is drawn and the wearer's arm shows. Two dots in an unused corner say how long
 * the sleeves are and whether it has a hood, so the figure can add the turned cuff and the hood.
 */
final class TeeMaker {
    static final int UW = 56, UH = 16, CX = 16, CY = 62, CW = 132, CH = 198, MAGIC = 0xFF4E5457;
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "tee_preview");
    static final int[] COLOURS = {0x141414, 0xF2F2F0, 0xC8102E, 0x6E6E6C, 0x16254A, 0x1F5C36, 0xF2C230, 0x5B2A86, 0xE87DA8, 0x7A4A2A, 0xE9E1CF, 0x2F6FB7, 0xE8742A, 0x7FB6D9, 0x3A3A3A, 0x7A1F2B};
    static final String[] COLOUR = {"NEGRO", "BLANCO", "ROJO", "GRIS", "AZUL MARINO", "VERDE", "AMARILLO", "VIOLETA", "ROSA", "MARRÓN", "CRUDO", "AZUL", "NARANJA", "CELESTE", "CARBÓN", "BORDÓ"};
    static final String[] SLEEVE = {"SIN MANGAS", "CORTAS", "LARGAS", "HOODIE"}, FACE = {"FRENTE", "ESPALDA", "TODA", "MANGA DER.", "MANGA IZQ."}, RES = {"PIXEL", "MEDIA", "ALTA"}, STYLE = {"LISA", "BASEBALL", "RINGER", "BICOLOR", "A MEDIDA"};
    static final int[] RES_S = {6, 12, 16};
    // a face you put pictures on: where it is on the garment, in units {x, y, w, h}
    static final int[][] RECT = {{4, 4, 8, 12}, {16, 4, 8, 12}, {0, 0, 56, 16}, {24, 4, 4, 12}, {48, 4, 4, 12}};

    static final class Layer {
        int[] px; int w, h, face, keyW, keyB, font, tcol = 1; float cx = 0.5f, cy = 0.35f, size = 0.7f, rot, op = 1, bri, con, sat; boolean flip, outline = true; String text;
        Layer copy() { Layer l = new Layer(); l.px = px; l.w = w; l.h = h; l.face = face; l.keyW = keyW; l.keyB = keyB; l.cx = cx; l.cy = cy; l.size = size; l.rot = rot; l.op = op; l.bri = bri; l.con = con; l.sat = sat; l.flip = flip; l.text = text; l.font = font; l.tcol = tcol; l.outline = outline; return l; }
        String sig() { return System.identityHashCode(px) + "," + face + "," + keyW + "," + keyB + "," + cx + "," + cy + "," + size + "," + rot + "," + op + "," + bri + "," + con + "," + sat + "," + flip + "," + text + "," + font + "," + tcol + "," + outline; }
    }
    /** Which part the palette paints: body, collar, right sleeve, left sleeve, both sleeves, cuffs, thread. */
    static int part;
    static final String[] PART = {"CUERPO", "CUELLO", "MANGA D", "MANGA I", "MANGAS", "PUÑOS", "HILO", "DISEÑO"};

    // ---- undo: every finished change is one step
    record Snap(String sig, List<Layer> layers, int[] g) { }
    static final List<Snap> hist = new ArrayList<>();
    static int at = -1;
    static int[] globals() { return new int[]{body, right, left, cuff, collar, seam, sleeves, face, res, style, wear, seamK, general ? 1 : 0, pat, pat2}; }
    static String sig() { StringBuilder b = new StringBuilder(java.util.Arrays.toString(globals())); for (Layer l : layers) b.append('|').append(l.sig()); return b.toString(); }
    static void commit() {
        String g = sig();
        if (at >= 0 && hist.get(at).sig().equals(g)) return;
        while (hist.size() > at + 1) hist.remove(hist.size() - 1);
        List<Layer> c = new ArrayList<>(); for (Layer l : layers) c.add(l.copy());
        hist.add(new Snap(g, c, globals()));
        if (hist.size() > 60) hist.remove(0);
        at = hist.size() - 1;
    }
    static void restore(Snap n) {
        layers.clear(); for (Layer l : n.layers()) layers.add(l.copy());
        int[] v = n.g(); body = v[0]; right = v[1]; left = v[2]; cuff = v[3]; collar = v[4]; seam = v[5]; sleeves = v[6]; face = v[7]; res = v[8]; style = v[9]; wear = v[10]; seamK = v[11]; general = v[12] == 1; pat = v[13]; pat2 = v[14];
        if (sel >= layers.size()) sel = -1;
        dirty = true;
    }
    static void undo() { commit(); if (at > 0) restore(hist.get(--at)); }
    static void redo() { if (at < hist.size() - 1) restore(hist.get(++at)); }

    static final List<Layer> layers = new ArrayList<>();
    /** Colours (places in COLOURS) of the body, the right and left sleeves, the cuffs and hem, the collar, the seams. */
    static int body, right, left, cuff, collar, seam = 3;
    static int sleeves = 1, face, sel = -1, res = 1, style, wear, seamK = 50, pat, pat2 = 1;
    static final String[] PATTERN = {"LISO", "RAYAS", "RAYAS FINAS", "VERTICALES", "CUADROS", "DEGRADÉ", "TIE-DYE", "CAMUFLAJE"};
    static boolean general, dirty = true;
    static DynamicTexture tex;
    static int[] atlas = new int[0];
    static int S = 12, AW = UW * 12, AH = UH * 12;

    static int rows() { return sleeves == 0 ? 0 : sleeves == 1 ? 5 : 12; }

    /** A ready-made cut: which colours go where. */
    static void preset(int s) {
        style = s;
        switch (s) {
            case 0 -> { right = left = cuff = collar = body; }
            case 1 -> { body = 1; right = left = 4; collar = 4; cuff = 4; sleeves = Math.max(1, sleeves); }   // baseball: light body, dark sleeves and collar
            case 2 -> { right = left = body; collar = cuff = body == 0 ? 1 : 0; }                              // ringer: the collar and the cuffs in another colour
            case 3 -> { right = body; left = cuff = collar = body == 2 ? 0 : 2; }                              // one sleeve of another colour
            default -> { }
        }
        dirty = true;
    }

    static void add(java.nio.file.Path p) {
        try {
            Images.Decoded d = Images.decodeRaw(java.nio.file.Files.readAllBytes(p));
            Layer l = new Layer();
            l.px = d.frames()[0]; l.w = d.w(); l.h = d.h(); l.face = general ? 2 : face == 2 ? 0 : face;
            if (l.face == 2) { l.cx = 0; l.cy = 0; l.size = 1; }
            if (l.face >= 3) { l.cy = 0.22f; l.size = 0.8f; }
            layers.add(l);
            sel = layers.size() - 1;
            dirty = true;
            commit();
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ROPA", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
        }
    }

    static int mix(int c, int to, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) ((c >> 16 & 255) + ((to >> 16 & 255) - (c >> 16 & 255)) * t), g = (int) ((c >> 8 & 255) + ((to >> 8 & 255) - (c >> 8 & 255)) * t), b = (int) ((c & 255) + ((to & 255) - (c & 255)) * t);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
    /** Lighter (k > 1) or darker; dark cloth takes its highlights as a lift, so black still shows its folds. */
    static int lit(int c, float k) { return k >= 1 ? mix(c, 0xFFFFFFFF, (k - 1) * 0.9f) : mix(c, 0xFF000000, 1 - k); }
    static float hash(int x, int y) { int h = x * 374761393 + y * 668265263; h = (h ^ h >>> 13) * 1274126177; return ((h ^ h >>> 16) & 0xFFFF) / 65535f; }
    static int over(int d, int s) {
        int al = s >>> 24;
        int r = ((s >> 16 & 255) * al + (d >> 16 & 255) * (255 - al)) / 255, g = ((s >> 8 & 255) * al + (d >> 8 & 255) * (255 - al)) / 255, b = ((s & 255) * al + (d & 255) * (255 - al)) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
    /** A picture's colour at fx, fy (in its own dots), smoothed between them: no stair-steps when it is drawn bigger. */
    static int sample(Layer l, float fx, float fy) {
        fx = Math.max(0, Math.min(l.w - 1.001f, fx - 0.5f)); fy = Math.max(0, Math.min(l.h - 1.001f, fy - 0.5f));
        int x = (int) fx, y = (int) fy, x1 = Math.min(l.w - 1, x + 1), y1 = Math.min(l.h - 1, y + 1);
        float tx = fx - x, ty = fy - y;
        int a = l.px[y * l.w + x], b = l.px[y * l.w + x1], c = l.px[y1 * l.w + x], d = l.px[y1 * l.w + x1], out = 0;
        for (int sh = 24; sh >= 0; sh -= 8) {
            float top = (a >>> sh & 255) + ((b >>> sh & 255) - (a >>> sh & 255)) * tx, bot = (c >>> sh & 255) + ((d >>> sh & 255) - (c >>> sh & 255)) * tx;
            out |= Math.round(top + (bot - top) * ty) << sh;
        }
        return adjust(l, out);
    }

    /** Takes out the whites (and/or the blacks) of a picture: everything within its range turns clear, with a soft edge. */
    static int adjust(Layer l, int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        float a = l.op;
        if (l.keyW > 0) a = Math.min(a, ((255 - Math.min(r, Math.min(g, b))) - l.keyW * 2.55f) / 24f);
        if (l.keyB > 0) a = Math.min(a, (Math.max(r, Math.max(g, b)) - l.keyB * 2.55f) / 24f);
        a = Math.max(0, Math.min(1, a));
        if (l.bri != 0 || l.con != 0 || l.sat != 0) {   // brightness, contrast, saturation
            float f = 1 + l.con, add = l.bri * 255;
            float rr = (r - 128) * f + 128 + add, gg = (g - 128) * f + 128 + add, bb = (b - 128) * f + 128 + add, lum = rr * 0.3f + gg * 0.59f + bb * 0.11f, k = 1 + l.sat;
            r = clamp(lum + (rr - lum) * k); g = clamp(lum + (gg - lum) * k); b = clamp(lum + (bb - lum) * k);
        }
        return (int) ((c >>> 24) * a) << 24 | r << 16 | g << 8 | b;
    }
    /** Smooth noise in units, 0..1. */
    static float noise(float x, float y) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float tx = x - x0, ty = y - y0; tx = tx * tx * (3 - 2 * tx); ty = ty * ty * (3 - 2 * ty);
        float a = hash(x0, y0), b = hash(x0 + 1, y0), c = hash(x0, y0 + 1), d = hash(x0 + 1, y0 + 1);
        return a + (b - a) * tx + (c - a + (a - b - c + d) * tx) * ty;
    }
    /** The cloth's own design, in its colour and the second one. */
    static int pattern(float ux, float uy, int c, int alt) {
        return switch (pat) {
            case 1 -> (int) (uy * 0.9f) % 2 == 0 ? c : alt;
            case 2 -> (int) (uy * 3f) % 2 == 0 ? c : alt;
            case 3 -> (int) (ux * 1.2f) % 2 == 0 ? c : alt;
            case 4 -> { int a = (int) (ux * 1.2f) % 2, b = (int) (uy * 1.2f) % 2; yield a + b == 2 ? alt : a + b == 1 ? mix(c, alt, 0.5f) : c; }
            case 5 -> mix(c, alt, Math.min(1, uy / 16f * 1.2f));
            case 6 -> { float dx = (ux % 24) - 8, dy = uy - 9, d = (float) Math.hypot(dx, dy), ang = (float) Math.atan2(dy, dx);
                float v = (float) Math.sin(d * 1.1f + ang * 3 + noise(ux * 0.7f, uy * 0.7f) * 3); yield mix(c, alt, 0.5f + 0.5f * v); }
            case 7 -> { float n = noise(ux * 0.45f, uy * 0.45f) * 0.65f + noise(ux * 1.1f + 7, uy * 1.1f) * 0.35f;
                yield n < 0.4f ? c : n < 0.55f ? mix(c, alt, 0.5f) : n < 0.7f ? alt : lit(c, 0.6f); }
            default -> c;
        };
    }
    static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v))); }
    static Layer cur() { return layers.isEmpty() ? null : layers.get(sel >= 0 && sel < layers.size() ? sel : layers.size() - 1); }

    static void bake() {
        S = RES_S[res]; AW = UW * S; AH = UH * S;
        if (atlas.length != AW * AH) { atlas = new int[AW * AH]; if (tex != null) { tex.close(); tex = null; } }
        java.util.Arrays.fill(atlas, 0);
        float[] shade = new float[AW * AH];
        int[] seamAt = new int[AW * AH];   // 0 none, 1 a seam's line, 2 a stitch on it
        int rows = rows();
        int cBody = 0xFF000000 | COLOURS[body], cR = 0xFF000000 | COLOURS[right], cL = 0xFF000000 | COLOURS[left], cCuff = 0xFF000000 | COLOURS[cuff], cCol = 0xFF000000 | COLOURS[collar];
        float px = 1f / S;   // one dot, in units
        for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) {
            float ux = (x + 0.5f) / S, uy = (y + 0.5f) / S;
            int i = y * AW + x, col = 0;
            float sh = 1;
            int sm = 0;
            boolean stitch = (int) ((ux + uy) * 3) % 2 == 0;
            if (ux < 24) {   // ---- the torso
                if (uy < 4) { if (ux < 4 || ux >= 20) continue; col = cBody; sh = ux < 12 ? 1.04f : 0.7f; if (ux < 12 && Math.abs(ux - 8) < 2.2f && Math.abs(uy - 2) < 1.6f) { col = cCol; sh = 0.75f; } }   // shoulders (the neck's ring on them), and underneath
                else {
                    float row = uy - 4, lx;
                    int strip = ux < 4 ? 0 : ux < 12 ? 1 : ux < 16 ? 2 : 3;
                    col = cBody;
                    if (strip == 1 || strip == 3) {
                        lx = strip == 1 ? ux - 4 : ux - 16;
                        float side = Math.abs(lx - 4) / 4;
                        sh = 1.05f - 0.22f * side * side;                                                          // round: lighter down the middle
                        sh += (float) Math.sin(lx * 2.3f + (strip == 1 ? 1 : 2.4f)) * 0.05f * (row / 12f);            // folds, deeper towards the waist
                        sh += (float) Math.sin(lx * 0.9f + row * 1.7f) * 0.03f * (row > 5 ? 1 : 0.3f);                // the pull across the belly
                        if (strip == 1) sh += 0.05f * (float) Math.exp(-((row - 3) * (row - 3) + (lx - 4) * (lx - 4)) / 6f);   // the chest
                        float nx = (lx - 4) / (strip == 1 ? 1.75f : 1.9f), ny = row / (strip == 1 ? 1.5f : 0.75f), nr = nx * nx + ny * ny;
                        if (nr < 1.7f) { col = cCol; sh = 0.92f + ((int) (ux * 4) % 2 == 0 ? 0.07f : -0.05f); if (nr < 0.62f) { sh = 0.55f; } else if (nr > 1.45f) sm = stitch ? 2 : 1; }   // the collar: ribbed, dark inside, a seam round it
                        if (lx < 0.22f || lx > 7.78f) sm = Math.max(sm, 1);                                           // side seams
                        if (row < 0.2f && nr >= 1.7f) sm = Math.max(sm, 1);                                           // shoulder seam
                    } else {
                        lx = strip == 0 ? ux : ux - 12;
                        sh = 0.8f - 0.12f * Math.max(0, 1 - row / 4f);                                                // the sides, darker, most under the arm
                    }
                    if (row > 10.9f) { col = mix(cBody, cCuff, 0.0f); sh *= 0.94f; if (row < 10.9f + Math.max(px, 0.14f)) sm = stitch ? 2 : 1; }   // the hem, turned up and stitched
                }
            } else {   // ---- an arm
                boolean isR = ux < 40;
                float ax = ux - (isR ? 24 : 40);
                int base = isR ? cR : cL;
                if (rows == 0) continue;
                if (uy < 4) { if (ax >= 4 && ax < 8) { col = base; sh = 1.05f; } else if (ax >= 8 && ax < 12 && rows == 12) { col = cCuff; sh = 0.7f; } else continue; }
                else {
                    float row = uy - 4;
                    if (row >= rows) continue;
                    int strip = (int) (ax / 4);
                    float lx = ax - strip * 4;
                    boolean outer = isR ? strip == 0 : strip == 2, inner = isR ? strip == 2 : strip == 0;
                    col = base;
                    sh = inner ? 0.8f : outer ? 1.04f : 0.95f - 0.06f * Math.abs(lx - 2) / 2;
                    if (rows == 12) sh += (float) Math.sin(row * 3.1f + lx * 0.6f) * 0.06f * (float) Math.exp(-(row - 6) * (row - 6) / 5f);   // creases at the elbow
                    sh += (float) Math.sin(lx * 2.1f + row * 0.8f) * 0.025f;
                    if (row < 0.2f) sm = 1;                                                                           // where the sleeve is set in
                    if (row >= rows - 1) { col = cCuff; sh = (rows == 12 ? 0.94f : 1f) + ((int) (ux * (rows == 12 ? 4 : 0)) % 2 == 0 ? 0.05f : -0.06f); if (row < rows - 1 + Math.max(px, 0.14f)) sm = stitch ? 2 : 1; }   // the cuff: ribbed when long, a turned band when short
                }
            }
            sh += (hash(x * 6 / S, y * 6 / S) - 0.5f) * 0.05f + (hash(x, y) - 0.5f) * 0.025f;   // the weave: coarse, and fine
            if (pat > 0 && (col == cBody || col == cR || col == cL)) col = pattern(ux, uy, col, 0xFF000000 | COLOURS[pat2]);
            atlas[i] = col; shade[i] = sh; seamAt[i] = sm;
        }
        for (Layer l : layers) if (l.face == 2) {   // pictures that cover all of it, repeating; their size is how often
            float step = l.w / (l.size * 8 * S);
            for (int i = 0; i < atlas.length; i++) if (atlas[i] != 0) atlas[i] = over(atlas[i], sample(l, Math.floorMod((int) ((i % AW) * step + l.cx * l.w), l.w) + 0.5f, Math.floorMod((int) ((i / AW) * step + l.cy * l.h), l.h) + 0.5f));
        }
        for (int i = 0; i < atlas.length; i++) if (atlas[i] != 0) atlas[i] = lit(atlas[i], shade[i]);
        for (Layer l : layers) {   // pictures on a face: printed on the cloth, so its folds still show through a little
            if (l.face == 2) continue;
            int[] r = RECT[l.face];
            int fx = r[0] * S, fy = r[1] * S, fw = r[2] * S, fh = r[3] * S;
            float w = l.size * fw, h = w * l.h / l.w, mx = fx + l.cx * fw, my = fy + l.cy * fh, R = (float) Math.hypot(w, h) / 2;
            float cs = (float) Math.cos(Math.toRadians(l.rot)), sn = (float) Math.sin(Math.toRadians(l.rot));
            for (int y = Math.max(fy, (int) (my - R)); y < Math.min(fy + fh, (int) Math.ceil(my + R)); y++) for (int x = Math.max(fx, (int) (mx - R)); x < Math.min(fx + fw, (int) Math.ceil(mx + R)); x++) {
                int i = y * AW + x;
                if (atlas[i] == 0) continue;
                float dx = x + 0.5f - mx, dy = y + 0.5f - my, u = dx * cs + dy * sn, v = -dx * sn + dy * cs;   // turned back into the picture's own square
                if (Math.abs(u) > w / 2 || Math.abs(v) > h / 2) continue;
                float lu = (u / w + 0.5f) * l.w;
                int s = sample(l, l.flip ? l.w - lu : lu, (v / h + 0.5f) * l.h);
                atlas[i] = over(atlas[i], lit(s, 1 + (shade[i] - 1) * 0.5f) & 0xFFFFFF | s & 0xFF000000);
            }
        }
        if (seamK > 0) { int sc = 0xFF000000 | COLOURS[seam]; for (int i = 0; i < atlas.length; i++) if (atlas[i] != 0 && seamAt[i] != 0) atlas[i] = seamAt[i] == 2 ? mix(atlas[i], sc, seamK / 100f) : lit(atlas[i], 1 - 0.25f * seamK / 100f); }   // a seam: a shadow line, and its stitches in thread
        if (wear > 0) for (int i = 0; i < atlas.length; i++) {   // washed: greyer, with lighter specks
            if (atlas[i] == 0) continue;
            int x = i % AW * 6 / S, y = i / AW * 6 / S;
            atlas[i] = mix(atlas[i], 0xFF9A9A9A, wear / 100f * 0.45f);
            if (hash(x + 91, y + 17) * 100 < wear * 0.3f) atlas[i] = mix(atlas[i], 0xFFD0D0D0, 0.3f);
        }
        atlas[0] = 0xFF000000 | (sleeves == 3 ? 1 : 0) << 16 | rows << 8 | 0x57; atlas[1] = MAGIC;   // what it is, where nothing is drawn from
        if (tex == null) { tex = new DynamicTexture(AW, AH, true); Minecraft.getInstance().getTextureManager().register(TEX, tex); tex.setFilter(res > 0, false); }
        NativeImage img = tex.getPixels();
        for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) { int c = atlas[y * AW + x]; img.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16); }
        tex.upload();
        dirty = false;
    }

    /** A small choice: lit when it is the one chosen, its word fitted to its width. */
    static final class Chip extends net.minecraft.client.gui.components.Button {
        final boolean on; final int dot;
        Chip(int x, int y, int w, String t, boolean on, int dot, Runnable r) { super(x, y, w, 14, Component.literal(t), b -> { r.run(); }, DEFAULT_NARRATION); this.on = on; this.dot = dot; }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            var f = Minecraft.getInstance().font;
            int x = getX(), y = getY(); boolean hot = isHovered() && active;
            g.fill(x, y, x + width, y + height, on ? TEXT : hot ? ACTIVE : PANEL);
            if (!on) g.renderOutline(x, y, width, height, hot ? SOFT : LINE);
            Component t = ClientEvents.vt(getMessage().getString());
            int tx = x, tw = f.width(t), room = width - (dot != 0 ? 12 : 4);
            float k = Math.min(1, room / (float) Math.max(1, tw));
            if (dot != 0) { g.fill(x + 3, y + 4, x + 9, y + 10, dot); g.renderOutline(x + 3, y + 4, 6, 6, on ? INK : LINE); tx += 10; }
            g.pose().pushPose();
            g.pose().translate(tx + (width - (tx - x) - tw * k) / 2f, y + 7 - 4 * k, 0); g.pose().scale(k, k, 1);
            g.drawString(f, t, 0, 0, on ? INK : !active ? MUTED : hot ? TEXT : SOFT, false);
            g.pose().popPose();
        }
    }
    /** One colour of the palette. */
    static final class Swatch extends net.minecraft.client.gui.components.Button {
        final int c; final boolean on;
        Swatch(int x, int y, int sz, int c, boolean on, Runnable r) { super(x, y, sz, sz, Component.literal(COLOUR[c]), b -> r.run(), DEFAULT_NARRATION); this.c = c; this.on = on; }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY();
            g.fill(x, y, x + width, y + height, 0xFF000000 | COLOURS[c]);
            g.renderOutline(x, y, width, height, on ? TEXT : isHovered() ? SOFT : LINE);
            if (on) g.renderOutline(x - 1, y - 1, width + 2, height + 2, RED);
            if (isHovered()) setTooltip(net.minecraft.client.gui.components.Tooltip.create(ClientEvents.vt(COLOUR[c])));
        }
    }
    static int partColour() { return switch (part) { case 0 -> body; case 1 -> collar; case 2, 4 -> right; case 3 -> left; case 5 -> cuff; case 7 -> pat2; default -> seam; }; }
    static void paint(int c) {
        switch (part) { case 0 -> body = c; case 1 -> collar = c; case 2 -> right = c; case 3 -> left = c; case 4 -> right = left = c; case 5 -> cuff = c; case 7 -> pat2 = c; default -> seam = c; }
        if (part < 6) style = 4;
        dirty = true;
    }
    static <T extends net.minecraft.client.gui.components.AbstractWidget> T add(StickerScreen s, T w) { return s.addRenderableWidget(w); }
    static void chip(StickerScreen s, int x, int y, int w, String t, boolean on, Runnable r) { add(s, new Chip(x, y, w, t, on, 0, () -> { r.run(); dirty = true; s.rebuild(); })); }
    static Slider slide(StickerScreen s, int x, int y, int w, String name, double min, double max, double v, java.util.function.DoubleFunction<String> fmt, java.util.function.DoubleConsumer set) {
        return add(s, new Slider(x, y, w, name, min, max, v, fmt, d -> { set.accept(d); dirty = true; })).accent(RED);
    }
    static String pct(double v) { return Math.round(v * 100) + "%"; }
    static String signed(double v) { long n = Math.round(v * 100); return (n > 0 ? "+" : "") + n; }

    static final String[] FONT = {"SANS", "SERIF", "MONO", "CURSIVA", "GRUESA"};
    static java.awt.Font awt(int f) {
        return switch (f) {
            case 1 -> new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD, 64);
            case 2 -> new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.BOLD, 64);
            case 3 -> new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.BOLD | java.awt.Font.ITALIC, 64);
            case 4 -> new java.awt.Font("Impact", java.awt.Font.PLAIN, 72);
            default -> new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 64);
        };
    }
    /** A text drawn as a picture: its letter, its colour, a contrasting outline if asked. */
    static void render(Layer l) {
        String t = l.text == null || l.text.isEmpty() ? " " : l.text;
        java.awt.Font f = awt(l.font);
        var probe = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB).createGraphics();
        probe.setFont(f);
        var fm = probe.getFontMetrics();
        int pad = 8, w = Math.max(8, fm.stringWidth(t) + pad * 2), h = fm.getAscent() + fm.getDescent() + pad * 2;
        probe.dispose();
        var img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(f);
        int col = COLOURS[l.tcol], lum = (col >> 16 & 255) * 3 + (col >> 8 & 255) * 6 + (col & 255);
        if (l.outline) {
            var shape = f.createGlyphVector(g.getFontRenderContext(), t).getOutline(pad, pad + fm.getAscent());
            g.setStroke(new java.awt.BasicStroke(7, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.setColor(new java.awt.Color(lum > 1200 ? 0x141414 : 0xF2F2F0));
            g.draw(shape);
        }
        g.setColor(new java.awt.Color(col));
        g.drawString(t, pad, pad + fm.getAscent());
        g.dispose();
        int[] px = new int[w * h];
        img.getRGB(0, 0, w, h, px, 0, w);
        float keep = l.w == 0 ? 0 : l.size * w / (float) l.w;   // the letters stay the same height when the text grows
        l.px = px; l.w = w; l.h = h;
        if (keep > 0 && l.text != null) l.size = Math.max(0.1f, Math.min(3f, keep));
        dirty = true;
    }
    static void addText(String t) {
        Layer l = new Layer();
        l.text = t; l.face = general ? 2 : face == 2 ? 0 : face; l.size = 0.8f; l.cy = 0.3f;
        if (l.face >= 3) { l.cy = 0.22f; l.size = 0.8f; l.rot = 90; }
        render(l);
        layers.add(l);
        sel = layers.size() - 1;
        commit();
    }

    // ---- drafts: the bench as it is, kept on this computer (config/network-drafts)
    static int draftAt;
    static java.nio.file.Path draftDir() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/network-drafts"); }
    static List<java.nio.file.Path> drafts() {
        try (var st = java.nio.file.Files.list(draftDir())) { return st.filter(p -> p.toString().endsWith(".json")).sorted().toList(); } catch (Exception e) { return List.of(); }
    }
    static void saveDraft() {
        try {
            var o = new com.google.gson.JsonObject();
            var g = new com.google.gson.JsonArray(); for (int v : globals()) g.add(v); o.add("g", g);
            o.addProperty("name", StickerScreen.Maker.name);
            var ls = new com.google.gson.JsonArray();
            for (Layer l : layers) {
                var j = new com.google.gson.JsonObject();
                j.addProperty("w", l.w); j.addProperty("h", l.h); j.addProperty("face", l.face); j.addProperty("keyW", l.keyW); j.addProperty("keyB", l.keyB);
                j.addProperty("cx", l.cx); j.addProperty("cy", l.cy); j.addProperty("size", l.size); j.addProperty("rot", l.rot); j.addProperty("op", l.op);
                j.addProperty("bri", l.bri); j.addProperty("con", l.con); j.addProperty("sat", l.sat); j.addProperty("flip", l.flip);
                if (l.text != null) { j.addProperty("text", l.text); j.addProperty("font", l.font); j.addProperty("tcol", l.tcol); j.addProperty("outline", l.outline); }
                else {
                    var bi = new java.awt.image.BufferedImage(l.w, l.h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    bi.setRGB(0, 0, l.w, l.h, l.px, 0, l.w);
                    var out = new java.io.ByteArrayOutputStream();
                    javax.imageio.ImageIO.write(bi, "png", out);
                    j.addProperty("png", java.util.Base64.getEncoder().encodeToString(out.toByteArray()));
                }
                ls.add(j);
            }
            o.add("layers", ls);
            java.nio.file.Files.createDirectories(draftDir());
            java.nio.file.Files.writeString(draftDir().resolve(String.format("borrador-%d.json", System.currentTimeMillis())), o.toString());
            List<java.nio.file.Path> all = drafts();
            for (int i = 0; i < all.size() - 12; i++) java.nio.file.Files.deleteIfExists(all.get(i));   // the last 12
            draftAt = Math.max(0, drafts().size() - 1);
            NetworkMod.toasts.add(new NetworkMod.Toast(0xD8C8A8, "ROPA", "BORRADOR GUARDADO|En esta compu: ABRIR lo trae de vuelta."));
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ROPA", "No se pudo guardar el borrador."));
        }
    }
    static void loadDraft() {
        List<java.nio.file.Path> all = drafts();
        if (all.isEmpty()) return;
        draftAt = Math.floorMod(draftAt, all.size());
        try {
            var o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(all.get(draftAt))).getAsJsonObject();
            var ga = o.getAsJsonArray("g"); int[] v = globals();
            for (int i = 0; i < Math.min(v.length, ga.size()); i++) v[i] = ga.get(i).getAsInt();
            List<Layer> ls = new ArrayList<>();
            for (var e : o.getAsJsonArray("layers")) {
                var j = e.getAsJsonObject(); Layer l = new Layer();
                l.face = j.get("face").getAsInt(); l.keyW = j.get("keyW").getAsInt(); l.keyB = j.get("keyB").getAsInt();
                l.cx = j.get("cx").getAsFloat(); l.cy = j.get("cy").getAsFloat(); l.size = j.get("size").getAsFloat(); l.rot = j.get("rot").getAsFloat(); l.op = j.get("op").getAsFloat();
                l.bri = j.get("bri").getAsFloat(); l.con = j.get("con").getAsFloat(); l.sat = j.get("sat").getAsFloat(); l.flip = j.get("flip").getAsBoolean();
                if (j.has("text")) { l.text = j.get("text").getAsString(); l.font = j.get("font").getAsInt(); l.tcol = j.get("tcol").getAsInt(); l.outline = j.get("outline").getAsBoolean(); float sz = l.size; render(l); l.size = sz; }
                else {
                    var bi = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(j.get("png").getAsString())));
                    l.w = bi.getWidth(); l.h = bi.getHeight(); l.px = new int[l.w * l.h]; bi.getRGB(0, 0, l.w, l.h, l.px, 0, l.w);
                }
                ls.add(l);
            }
            restore(new Snap("", ls, v));
            if (o.has("name")) StickerScreen.Maker.name = o.get("name").getAsString();
            sel = -1;
            commit();
            draftAt++;
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ROPA", "Ese borrador no se pudo abrir."));
        }
    }

    /** The finer tools of a picture (light, colour, taking a background out): out of the way until asked for. */
    static boolean more;
    static final String[] STEPS = {"1 QUÉ ES", "2 CORTE Y TELA", "3 ESTAMPAS", "4 TERMINAR"};
    /** The bench, a step at a time (StickerScreen.Maker.step): 1 how the garment is cut and its colours, 2 its pictures and texts, 3 its name and out to the shop.
     *  Always there: the face being worked on (left), how it looks on you (right), the drafts and undo. */
    static void build(StickerScreen s) {
        if (hist.isEmpty()) commit();
        int st = StickerScreen.Maker.step;
        int x = 158, w = 228, cw = 55, gp = 2;
        // the face being worked on, under it
        String[] faces = {"FRENTE", "ESPALDA", "M. DER.", "M. IZQ."}; int[] fv = {0, 1, 3, 4};
        for (int k = 0; k < 4; k++) { int v = fv[k]; chip(s, CX + k * 33, CY + CH + 4, 32, faces[k], face == v && !general, () -> { face = v; general = false; sel = -1; }); }
        if (st == 2) chip(s, CX, CY + CH + 20, CW, general ? "PARA TODA LA PRENDA: SÍ" : "PARA TODA LA PRENDA: NO", general, () -> general = !general);
        if (st == 1) {
            // PRENDA
            for (int k = 0; k < 4; k++) { int v = k; chip(s, x + k * (cw + gp), 70, cw, STYLE[k], style == k, () -> preset(v)); }
            for (int k = 0; k < 4; k++) { int v = k; chip(s, x + k * (cw + gp), 86, cw, SLEEVE[k], sleeves == k, () -> sleeves = v); }
            chip(s, x, 102, w - 34, "DISEÑO DE TELA: " + PATTERN[pat], pat > 0, () -> pat = (pat + 1) % PATTERN.length);
            chip(s, x + w - 32, 102, 32, "◀", false, () -> pat = Math.floorMod(pat - 1, PATTERN.length));
            // COLOR: which part, then the palette
            int pw = (w - gp * 7) / 8;
            for (int k = 0; k < 8; k++) { int v = k; chip(s, x + k * (pw + gp), 130, pw, PART[k], part == k, () -> part = v); }
            for (int k = 0; k < COLOURS.length; k++) { int v = k; add(s, new Swatch(x + k * 14, 147, 13, k, partColour() == k, () -> { paint(v); s.rebuild(); })); }
        }
        // IMAGEN: the chosen picture or text
        Layer l = cur();
        int iy = 72, bw = (w - gp * 4) / 5;
        if (st == 2) {
            if (l == null) {   // (0.73) nothing chosen: two big ways to start, nothing else to read
                add(s, new Chip(x, iy, w / 2 - 2, "+ SUBIR UNA IMAGEN", false, 0xFF53FC18, () -> { java.nio.file.Path p = Pick.file(); if (p != null) add(p); s.rebuild(); }));
                add(s, new Chip(x + w / 2 + 2, iy, w - w / 2 - 2, "+ ESCRIBIR UN TEXTO", false, 0xFF00E5FF, () -> { addText("NETWORK"); s.rebuild(); }));
            } else {
            chip(s, x, iy, bw, "+ IMAGEN", false, () -> { java.nio.file.Path p = Pick.file(); if (p != null) add(p); });
            chip(s, x + (bw + gp), iy, bw, "+ TEXTO", false, () -> addText("NETWORK"));
            }
            if (l != null) {
                {   // (0.73) where it goes, in one touch: the usual places of a print; and which is on top
                    int py = l.text != null ? iy + 98 : more ? iy + 124 : iy + 84, qw = (w - gp * 4) / 5;
                    float[][] spot = {{0.5f, 0.38f, 0.55f}, {0.3f, 0.24f, 0.22f}, {0.7f, 0.24f, 0.22f}, {0.5f, 0.45f, 0.9f}, {0.5f, 0.78f, 0.4f}};
                    String[] sn = {"AL CENTRO", "LOGO IZQ.", "LOGO DER.", "GRANDE", "ABAJO"};
                    for (int k = 0; k < 5; k++) { float[] sp = spot[k]; chip(s, x + k * (qw + gp), py, qw, sn[k], false, () -> { Layer c = cur(); c.cx = sp[0]; c.cy = sp[1]; c.size = sp[2]; c.rot = 0; dirty = true; }); }
                    int tw = (w - gp * 2) / 3;
                    chip(s, x, py + 16, tw, "TRAER AL FRENTE", false, () -> { Layer c = cur(); layers.remove(c); layers.add(c); sel = layers.size() - 1; dirty = true; });
                    chip(s, x + tw + gp, py + 16, tw, "MANDAR AL FONDO", false, () -> { Layer c = cur(); layers.remove(c); layers.add(0, c); sel = 0; dirty = true; });
                    chip(s, x + (tw + gp) * 2, py + 16, w - (tw + gp) * 2, "CENTRAR", false, () -> { cur().cx = 0.5f; dirty = true; });
                }
                chip(s, x + (bw + gp) * 2, iy, bw, "DUPLICAR", false, () -> { Layer c = cur().copy(); c.cx += 0.06f; c.cy += 0.06f; layers.add(c); sel = layers.size() - 1; });
                chip(s, x + (bw + gp) * 3, iy, bw, l.flip ? "ESPEJO: SÍ" : "ESPEJAR", l.flip, () -> cur().flip = !cur().flip);
                chip(s, x + (bw + gp) * 4, iy, bw, "BORRAR", false, () -> { layers.remove(cur()); sel = -1; });
                int sw = (w - 8) / 2, x2 = x + sw + 8, y = iy + 20;
                slide(s, x, y, sw, "TAMAÑO", 0.1, 3, l.size, TeeMaker::pct, v -> cur().size = (float) v);
                slide(s, x2, y, sw, "GIRO", -180, 180, l.rot, v -> Math.round(v) + "°", v -> cur().rot = Math.round(v / 5) * 5f);
                slide(s, x, y + 20, sw, "OPACIDAD", 0, 1, l.op, TeeMaker::pct, v -> cur().op = (float) v);
                if (l.text != null) {   // a text: what it says, its letter, outline and colour
                    EditBox tb = s.addRenderableWidget(new EditBox(Minecraft.getInstance().font, x2, y + 21, sw, 16, Component.literal("texto")));
                    tb.setMaxLength(32); tb.setValue(l.text); tb.setResponder(v -> { Layer c = cur(); if (c != null && c.text != null && !v.equals(c.text)) { c.text = v; render(c); dirty = true; } });
                    chip(s, x, y + 42, sw, "LETRA: " + FONT[l.font], false, () -> { cur().font = (cur().font + 1) % FONT.length; render(cur()); });
                    chip(s, x2, y + 42, sw, l.outline ? "CONTORNO: SÍ" : "CONTORNO: NO", l.outline, () -> { cur().outline = !cur().outline; render(cur()); });
                    for (int k = 0; k < COLOURS.length; k++) { int v = k; add(s, new Swatch(x + k * 14, y + 62, 13, k, l.tcol == k, () -> { cur().tcol = v; render(cur()); dirty = true; s.rebuild(); })); }
                } else {
                    if (more) {
                        slide(s, x2, y + 20, sw, "BRILLO", -1, 1, l.bri, TeeMaker::signed, v -> cur().bri = (float) v);
                        slide(s, x, y + 40, sw, "CONTRASTE", -1, 1, l.con, TeeMaker::signed, v -> cur().con = (float) v);
                        slide(s, x2, y + 40, sw, "SATURACIÓN", -1, 1, l.sat, TeeMaker::signed, v -> cur().sat = (float) v);
                        slide(s, x, y + 60, sw, "QUITAR BLANCO", 0, 100, l.keyW, v -> v < 1 ? "NO" : Math.round(v) + "%", v -> cur().keyW = (int) Math.round(v));
                        slide(s, x2, y + 60, sw, "QUITAR NEGRO", 0, 100, l.keyB, v -> v < 1 ? "NO" : Math.round(v) + "%", v -> cur().keyB = (int) Math.round(v));
                    }
                    add(s, new Chip(x, more ? y + 84 : y + 44, w / 2 - 1, more ? "MENOS HERRAMIENTAS" : "MÁS HERRAMIENTAS", more, 0, () -> { more = !more; s.rebuild(); }));
                    add(s, new Chip(x + w / 2 + 1, more ? y + 84 : y + 44, w - w / 2 - 1, wand ? "VARITA: TOCÁ EL FONDO" : "VARITA MÁGICA", wand, 0, () -> { wand = !wand; s.rebuild(); }));   // (0.73) as on stickers: touch the background, it goes
                }
            }
            if (layers.size() > 1) {   // which picture: the arrows go through them
                chip(s, x + w - 64, 59, 14, "◀", false, () -> sel = Math.floorMod(layers.indexOf(cur()) - 1, layers.size()));
                chip(s, x + w - 14, 59, 14, "▶", false, () -> sel = Math.floorMod(layers.indexOf(cur()) + 1, layers.size()));
            }
        }
        // the right: the drafts and undo (always), then what the step asks
        int rx = 396, rw = 188, hw = 92;
        int nd = drafts().size();
        add(s, new Chip(rx, 58, 62, "GUARDAR BORRADOR", false, 0, () -> { saveDraft(); s.rebuild(); }));
        add(s, new Chip(rx + 64, 58, 58, nd == 0 ? "SIN BORRADORES" : "ABRIR " + (draftAt % nd + 1) + "/" + nd, false, 0, () -> { loadDraft(); s.rebuild(); })).active = nd > 0;
        add(s, new Chip(rx + rw - 60, 58, 29, "↶", false, 0, () -> { undo(); s.rebuild(); })).active = at > 0;
        add(s, new Chip(rx + rw - 29, 58, 29, "↷", false, 0, () -> { redo(); s.rebuild(); })).active = at < hist.size() - 1;
        if (st == 1) {
            slide(s, rx, 208, hw - 8, "COSTURAS", 0, 100, seamK, v -> Math.round(v) + "%", v -> seamK = (int) Math.round(v));
            slide(s, rx + hw + 12, 208, hw - 8, "DESGASTE", 0, 100, wear, v -> Math.round(v) + "%", v -> wear = (int) Math.round(v));
        }
        if (st != 3) {
            add(s, new Chip(rx, 290, 60, "◀ ATRÁS", false, 0, () -> { StickerScreen.Maker.step--; s.rebuild(); }));
            s.addRenderableWidget(new NButton(rx + 64, 288, rw - 64, 20, ClientEvents.vt("SIGUIENTE ▶"), b -> { StickerScreen.Maker.step++; s.rebuild(); }, false).primary(RED));
            return;
        }
        for (int k = 0; k < 3; k++) { int v = k; chip(s, rx + k * 47, 232, 46, RES[k], res == k, () -> res = v); }
        if (!StickerScreen.Maker.player) add(s, new Chip(rx + 141, 232, 47, RAR_SHORT[StickerScreen.Maker.rar], true, StickerScreen.RAR[StickerScreen.Maker.rar], () -> { StickerScreen.Maker.rar = (StickerScreen.Maker.rar + 1) % 4; s.rebuild(); }));
        EditBox name = s.addRenderableWidget(new EditBox(Minecraft.getInstance().font, rx, 250, rw, 16, Component.literal("nombre")));
        name.setMaxLength(24); name.setValue(StickerScreen.Maker.name); name.setHint(Component.literal("nombre de la prenda")); name.setResponder(v -> StickerScreen.Maker.name = v);
        add(s, new Chip(rx, 270, hw, "◀ ATRÁS", false, 0, () -> { StickerScreen.Maker.step--; s.rebuild(); }));
        add(s, new Chip(rx + hw + 4, 270, hw, "EMPEZAR DE NUEVO", false, 0, () -> { layers.clear(); sel = -1; body = 0; sleeves = 1; face = 0; wear = 0; seamK = 50; seam = 3; pat = 0; pat2 = 1; general = false; preset(0); commit(); StickerScreen.Maker.step = 1; s.rebuild(); }));
        s.addRenderableWidget(new NButton(rx, 288, rw, 20, ClientEvents.vt(StickerScreen.Maker.player ? "MANDAR A REVISIÓN" : "APROBAR: A LA TIENDA"), b -> approve(), false).primary(RED));
    }
    static final String[] RAR_SHORT = {"COMÚN", "RARO", "ÉPICO", "LEGEND."};

    /** Where the face being worked on is drawn: {x, y, w, h}, as tall as the bench and as wide as its shape asks. */
    static int[] canvas() { int[] r = RECT[face == 2 ? 0 : face]; int w = Math.min(CW, CH * r[2] / r[3]); return new int[]{CX + (CW - w) / 2, CY, w, CH}; }
    static boolean over(double mx, double my) { return mx >= CX && mx < CX + CW && my >= CY && my < CY + CH; }
    static float[] box(Layer l) { int[] c = canvas(); float w = l.size * c[2], h = w * l.h / l.w; return new float[]{c[0] + l.cx * c[2] - w / 2, c[1] + l.cy * c[3] - h / 2, w, h}; }

    /** The magic wand is on: a touch on the chosen picture takes away the colour there and all like it joined to it. */
    static boolean wand;
    static void down(double mx, double my) {
        if (wand && sel >= 0 && sel < layers.size()) {
            Layer l = layers.get(sel);
            float[] b = box(l);
            if (l.px != null && l.text == null && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {   // shortcut: a turned picture is touched as if straight; turn it after the wand
                int px = (int) ((mx - b[0]) / b[2] * l.w), py = (int) ((my - b[1]) / b[3] * l.h);
                if (l.flip) px = l.w - 1 - px;
                var img = new java.awt.image.BufferedImage(l.w, l.h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                img.setRGB(0, 0, l.w, l.h, l.px, 0, l.w);
                RadioMaker.wipe(img, Math.max(0, Math.min(l.w - 1, px)), Math.max(0, Math.min(l.h - 1, py)), 30);
                l.px = img.getRGB(0, 0, l.w, l.h, null, 0, l.w);   // (a new one: the steps back keep theirs)
                dirty = true;
                return;
            }
        }
        sel = -1;
        for (int i = layers.size() - 1; i >= 0; i--) {
            Layer l = layers.get(i);
            if (l.face == 2 && sel < 0) sel = i;   // (a picture of the whole garment is under everything: taken when nothing else is there)
            float[] b = box(l);
            if (l.face == face && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) { sel = i; return; }
        }
    }

    static void drag(double dx, double dy) { if (sel >= 0 && sel < layers.size()) { Layer l = layers.get(sel); int[] c = canvas(); float k = l.face == 2 ? -0.4f : 1; l.cx += (float) dx / c[2] * k; l.cy += (float) dy / c[3] * k; dirty = true; } }
    static void wheel(double sy) { if (sel >= 0 && sel < layers.size()) { Layer l = layers.get(sel); l.size = Math.max(0.1f, Math.min(3f, l.size * (sy > 0 ? 1.08f : 1 / 1.08f))); dirty = true; } }

    static void draw(GuiGraphics g, StickerScreen s, float a) {
        if (dirty || tex == null) bake();
        int[] c = canvas(), r = RECT[face == 2 ? 0 : face];
        g.fill(CX - 1, CY - 1, CX + CW + 1, CY + CH + 1, alpha(LINE, a));
        g.fill(CX, CY, CX + CW, CY + CH, 0xFF0C0C0C);
        RenderSystem.enableBlend();
        g.blit(TEX, c[0], c[1], c[2], c[3], r[0] * S, r[1] * S, r[2] * S, r[3] * S, AW, AH);
        if (sel >= 0 && sel < layers.size() && layers.get(sel).face == face) { float[] b = box(layers.get(sel)); g.renderOutline(Math.round(b[0]), Math.round(b[1]), Math.round(b[2]), Math.round(b[3]), TEXT); }
        int st = StickerScreen.Maker.step;
        body(g, st == 2 ? "arrastrá: mover · rueda: tamaño · ctrl+z: deshacer" : "ctrl+z: deshacer", CX, CY + CH + 40, alpha(MUTED, a));
        if (st == 2 && layers.isEmpty()) {   // (0.73) an empty garment says what to do
            g.fill(CX + 6, CY + CH / 2 - 26, CX + CW - 6, CY + CH / 2 + 26, 0xD0070707);
            String[] hs = {"ARRASTRÁ ACÁ", "UNA IMAGEN", "o tocá + SUBIR"};
            for (int k = 0; k < 3; k++) label(g, hs[k], CX + (CW - Ui.width(hs[k], k < 2 ? 1f : 0.75f)) / 2, CY + CH / 2 - 20 + k * 14, k < 2 ? 1f : 0.75f, alpha(k < 2 ? TEXT : MUTED, a));
        }
        if (st == 2 && cur() == null && !layers.isEmpty()) body(g, "Tocá una estampa en la prenda para cambiarla.", 158, 96, alpha(MUTED, a));
        if (st == 2 && cur() == null) { String[] how = {"1  Subí una imagen o escribí un texto.", "2  Elegí dónde va: AL CENTRO, LOGO, GRANDE…", "3  Tocá SIGUIENTE cuando te guste."}; for (int k = 0; k < 3; k++) body(g, how[k], 158, 116 + k * 13, alpha(k == 0 ? SOFT : MUTED, a)); }
        int sx = CX;
        for (int k = 0; k < 4; k++) { label(g, STEPS[k], sx, 314, 0.8f, alpha(k == st ? TEXT : k < st ? SOFT : MUTED, a)); sx += Ui.width(STEPS[k], 0.8f) + 7; }   // where you are
        int x = 158;
        Layer l = cur();
        if (st == 1) { label(g, "PRENDA", x, 60, 0.8f, alpha(MUTED, a)); label(g, "COLOR DE", x, 120, 0.8f, alpha(MUTED, a)); label(g, "TERMINACIÓN", 400, 198, 0.8f, alpha(MUTED, a)); }
        if (st == 2) {
            label(g, layers.isEmpty() ? "IMÁGENES Y TEXTOS" : (l != null && l.text != null ? "TEXTO " : "IMAGEN ") + (layers.indexOf(l) + 1) + " DE " + layers.size(), x, 62, 0.8f, alpha(MUTED, a));
            if (l == null) body(g, layers.isEmpty() ? "Agregá una imagen (o soltala acá) o un texto." : "Tocá una imagen o un texto de la prenda para cambiarlo.", x, 98, alpha(SOFT, a));
        }
        if (st == 3) { label(g, StickerScreen.Maker.player ? "DEFINICIÓN" : "DEFINICIÓN Y RAREZA", 400, 222, 0.8f, alpha(MUTED, a)); body(g, StickerScreen.Maker.player ? "Ponele un nombre y mandala: la revisa el admin antes de salir." : "Ponele un nombre y aprobala: sale a la tienda.", x, 72, alpha(SOFT, a)); }
        label(g, "PUESTA", 400, 78, 0.8f, alpha(MUTED, a));
        g.fill(392, 58, 393, 310, alpha(LINE, a)); g.fill(152, 58, 153, 310, alpha(LINE, a));
        var mc = Minecraft.getInstance();
        if (mc.player == null || a < 0.5f) return;
        Uniform.preview = TEX; Uniform.previewInfo = new int[]{1, rows(), sleeves == 3 ? 1 : 0};   // your figure, turning, in it
        // (0.73) still, showing the side you are working on: turning, the shirt could not be looked at
        var pl = mc.player;
        float by = pl.yBodyRot, byo = pl.yBodyRotO, hy = pl.yHeadRot, hyo = pl.yHeadRotO, yr = pl.getYRot(), xr = pl.getXRot();
        float look = 180 + (face == 1 ? 180 : face == 3 ? 70 : face == 4 ? -70 : 0);
        pl.yBodyRot = pl.yBodyRotO = pl.yHeadRot = pl.yHeadRotO = look; pl.setYRot(look); pl.setXRot(0);
        try { net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, 490, 190, 58, new org.joml.Vector3f(), new org.joml.Quaternionf().rotateZ(3.14159f), null, pl); }
        finally { Uniform.preview = null; pl.yBodyRot = by; pl.yBodyRotO = byo; pl.yHeadRot = hy; pl.yHeadRotO = hyo; pl.setYRot(yr); pl.setXRot(xr); }
    }

    /** Approved: the picture goes to the server, and when it has it, into the shop. */
    static void approve() {
        try {
            if (dirty) bake();
            java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(AW, AH, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            bi.setRGB(0, 0, AW, AH, atlas, 0, AW);
            java.nio.file.Path tmp = java.nio.file.Files.createTempFile("network-tee", ".png");
            javax.imageio.ImageIO.write(bi, "png", tmp.toFile());
            StickerScreen.Maker.kind = 3; StickerScreen.Maker.step = 2;
            StickerScreen.Maker.pendingKey = Images.importFile(tmp);
            java.nio.file.Files.deleteIfExists(tmp);
            Images.upload(StickerScreen.Maker.pendingKey);
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ROPA", e.getMessage() == null ? "No se pudo guardar la prenda." : e.getMessage()));
        }
    }
}
