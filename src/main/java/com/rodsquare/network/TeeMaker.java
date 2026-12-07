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

    static final class Layer { int[] px; int w, h, face, keyW, keyB; float cx = 0.5f, cy = 0.35f, size = 0.7f; }
    static final int[] KEY = {0, 10, 25, 40, 60, 80};

    static final List<Layer> layers = new ArrayList<>();
    /** Colours (places in COLOURS) of the body, the right and left sleeves, the cuffs and hem, the collar, the seams. */
    static int body, right, left, cuff, collar, seam = 3;
    static int sleeves = 1, face, sel = -1, res = 1, style, wear, seamK = 50;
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
        return key(l, out);
    }

    /** Takes out the whites (and/or the blacks) of a picture: everything within its range turns clear, with a soft edge. */
    static int key(Layer l, int c) {
        if (l.keyW == 0 && l.keyB == 0) return c;
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        float a = 1;
        if (l.keyW > 0) a = Math.min(a, ((255 - Math.min(r, Math.min(g, b))) - l.keyW * 2.55f) / 24f);
        if (l.keyB > 0) a = Math.min(a, (Math.max(r, Math.max(g, b)) - l.keyB * 2.55f) / 24f);
        a = Math.max(0, Math.min(1, a));
        return (int) ((c >>> 24) * a) << 24 | c & 0xFFFFFF;
    }
    static Layer cur() { return layers.isEmpty() ? null : layers.get(sel >= 0 && sel < layers.size() ? sel : layers.size() - 1); }
    static int next(int v) { for (int k : KEY) if (k > v) return k; return 0; }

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
            float w = l.size * fw, h = w * l.h / l.w, x0 = fx + l.cx * fw - w / 2, y0 = fy + l.cy * fh - h / 2;
            for (int y = Math.max(fy, (int) y0); y < Math.min(fy + fh, (int) Math.ceil(y0 + h)); y++) for (int x = Math.max(fx, (int) x0); x < Math.min(fx + fw, (int) Math.ceil(x0 + w)); x++) {
                int i = y * AW + x;
                if (atlas[i] == 0) continue;
                int s = sample(l, (x + 0.5f - x0) / w * l.w, (y + 0.5f - y0) / h * l.h);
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

    static NButton pick(StickerScreen s, String what, int x, int y, int w, int now, java.util.function.IntConsumer set) {
        NButton b = s.btn(what + ": " + COLOUR[now], x, y, w, () -> { set.accept((now + 1) % COLOURS.length); style = 4; dirty = true; s.rebuild(); });
        b.accent(0xFF000000 | COLOURS[now]);
        return b;
    }

    static void build(StickerScreen s) {
        int x = 158, y = 60, st = 18, w = 228, h = 112, x2 = x + 116;
        s.btn("AGREGAR IMAGEN (O SOLTALA ACÁ)", x, y, w, () -> { java.nio.file.Path p = Pick.file(); if (p != null) add(p); });
        s.btn("CARA: " + FACE[face], x, y + st, h, () -> { face = face == 0 ? 1 : face == 1 ? 3 : face == 3 ? 4 : 0; sel = -1; s.rebuild(); });   // where the next picture goes, and what the bench shows
        s.btn(general ? "TEXTURA TOTAL: SÍ" : "TEXTURA TOTAL: NO", x2, y + st, h, () -> { general = !general; s.rebuild(); });
        s.btn("ESTILO: " + STYLE[style], x, y + st * 2, h, () -> { preset((style + 1) % 4); s.rebuild(); });
        s.btn("MANGAS: " + SLEEVE[sleeves], x2, y + st * 2, h, () -> { sleeves = (sleeves + 1) % 4; dirty = true; s.rebuild(); });
        pick(s, "CUERPO", x, y + st * 3, h, body, v -> body = v);
        pick(s, "CUELLO", x2, y + st * 3, h, collar, v -> collar = v);
        pick(s, "MANGA DER.", x, y + st * 4, h, right, v -> right = v);
        pick(s, "MANGA IZQ.", x2, y + st * 4, h, left, v -> left = v);
        pick(s, "PUÑOS", x, y + st * 5, h, cuff, v -> cuff = v);
        pick(s, "HILO", x2, y + st * 5, h, seam, v -> seam = v);
        s.btn("COSTURAS: " + seamK, x, y + st * 6, h, () -> { seamK = (seamK + 25) % 125; dirty = true; s.rebuild(); });
        s.btn("DESGASTE: " + wear, x2, y + st * 6, h, () -> { wear = (wear + 25) % 125; dirty = true; s.rebuild(); });
        s.btn("DEFINICIÓN: " + RES[res], x, y + st * 7, h, () -> { res = (res + 1) % 3; dirty = true; s.rebuild(); });
        s.btn(StickerScreen.RAR_NAME[StickerScreen.Maker.rar], x2, y + st * 7, h, () -> { StickerScreen.Maker.rar = (StickerScreen.Maker.rar + 1) % 4; s.rebuild(); }).accent(StickerScreen.RAR[StickerScreen.Maker.rar]);
        s.btn("BORRAR IMAGEN", x, y + st * 8, h, () -> { if (!layers.isEmpty()) { layers.remove(sel >= 0 && sel < layers.size() ? sel : layers.size() - 1); sel = -1; dirty = true; } });   // the chosen one, or the last put on
        s.btn("REINICIAR", x2, y + st * 8, h, () -> { layers.clear(); sel = -1; body = 0; sleeves = 1; face = 0; wear = 0; seamK = 50; seam = 3; preset(0); s.rebuild(); });
        Layer kl = cur();   // the chosen picture, or the last put on
        s.btn("QUITAR BLANCO: " + (kl == null || kl.keyW == 0 ? "NO" : kl.keyW + "%"), x, y + st * 9, h, () -> { Layer l = cur(); if (l != null) { l.keyW = next(l.keyW); dirty = true; } s.rebuild(); });
        s.btn("QUITAR NEGRO: " + (kl == null || kl.keyB == 0 ? "NO" : kl.keyB + "%"), x2, y + st * 9, h, () -> { Layer l = cur(); if (l != null) { l.keyB = next(l.keyB); dirty = true; } s.rebuild(); });
        EditBox name = s.addRenderableWidget(new EditBox(Minecraft.getInstance().font, x, y + st * 10 + 1, w, 16, Component.literal("nombre")));
        name.setMaxLength(24); name.setValue(StickerScreen.Maker.name); name.setHint(Component.literal("nombre de la prenda")); name.setResponder(v -> StickerScreen.Maker.name = v);
        s.btn("ES UN: REMERA", x, y + st * 11 + 2, h, () -> { StickerScreen.Maker.kind = 0; s.rebuild(); });
        s.addRenderableWidget(new NButton(x2, y + st * 11 + 2, h, 16, ClientEvents.vt("APROBAR: A LA TIENDA"), b -> approve(), false).primary(RED));
    }

    /** Where the face being worked on is drawn: {x, y, w, h}, as tall as the bench and as wide as its shape asks. */
    static int[] canvas() { int[] r = RECT[face == 2 ? 0 : face]; int w = Math.min(CW, CH * r[2] / r[3]); return new int[]{CX + (CW - w) / 2, CY, w, CH}; }
    static boolean over(double mx, double my) { return mx >= CX && mx < CX + CW && my >= CY && my < CY + CH; }
    static float[] box(Layer l) { int[] c = canvas(); float w = l.size * c[2], h = w * l.h / l.w; return new float[]{c[0] + l.cx * c[2] - w / 2, c[1] + l.cy * c[3] - h / 2, w, h}; }

    static void down(double mx, double my) {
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
        body(g, "click: elegir · arrastrar: mover · rueda: tamaño", CX, CY + CH + 6, alpha(MUTED, a));
        body(g, layers.size() + (layers.size() == 1 ? " imagen" : " imágenes") + " · " + AW + "×" + AH + " · sin manga se ve tu brazo", CX, CY + CH + 18, alpha(MUTED, a));
        label(g, "PUESTA", 400, 64, 1f, alpha(TEXT, a));
        var mc = Minecraft.getInstance();
        if (mc.player == null || a < 0.5f) return;
        Uniform.preview = TEX; Uniform.previewInfo = new int[]{1, rows(), sleeves == 3 ? 1 : 0};   // your figure, turning, in it
        try { net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, 490, 262, 82, new org.joml.Vector3f(), new org.joml.Quaternionf().rotateZ(3.14159f).rotateY(Util.getMillis() / 1400f), null, mc.player); }
        finally { Uniform.preview = null; }
    }

    /** Approved: the picture goes to the server, and when it has it, into the shop. */
    static void approve() {
        try {
            if (dirty) bake();
            java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(AW, AH, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            bi.setRGB(0, 0, AW, AH, atlas, 0, AW);
            java.nio.file.Path tmp = java.nio.file.Files.createTempFile("network-tee", ".png");
            javax.imageio.ImageIO.write(bi, "png", tmp.toFile());
            StickerScreen.Maker.kind = 3;
            StickerScreen.Maker.pendingKey = Images.importFile(tmp);
            java.nio.file.Files.deleteIfExists(tmp);
            Images.upload(StickerScreen.Maker.pendingKey);
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "ROPA", e.getMessage() == null ? "No se pudo guardar la prenda." : e.getMessage()));
        }
    }
}
