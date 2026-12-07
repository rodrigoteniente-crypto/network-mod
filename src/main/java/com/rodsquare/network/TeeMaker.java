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
        int[] px; int w, h, face, keyW, keyB; float cx = 0.5f, cy = 0.35f, size = 0.7f, rot, op = 1, bri, con, sat; boolean flip;
        Layer copy() { Layer l = new Layer(); l.px = px; l.w = w; l.h = h; l.face = face; l.keyW = keyW; l.keyB = keyB; l.cx = cx; l.cy = cy; l.size = size; l.rot = rot; l.op = op; l.bri = bri; l.con = con; l.sat = sat; l.flip = flip; return l; }
        String sig() { return System.identityHashCode(px) + "," + face + "," + keyW + "," + keyB + "," + cx + "," + cy + "," + size + "," + rot + "," + op + "," + bri + "," + con + "," + sat + "," + flip; }
    }
    /** Which part the palette paints: body, collar, right sleeve, left sleeve, both sleeves, cuffs, thread. */
    static int part;
    static final String[] PART = {"CUERPO", "CUELLO", "MANGA D", "MANGA I", "MANGAS", "PUÑOS", "HILO"};

    // ---- undo: every finished change is one step
    record Snap(String sig, List<Layer> layers, int[] g) { }
    static final List<Snap> hist = new ArrayList<>();
    static int at = -1;
    static int[] globals() { return new int[]{body, right, left, cuff, collar, seam, sleeves, face, res, style, wear, seamK, general ? 1 : 0}; }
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
        int[] v = n.g(); body = v[0]; right = v[1]; left = v[2]; cuff = v[3]; collar = v[4]; seam = v[5]; sleeves = v[6]; face = v[7]; res = v[8]; style = v[9]; wear = v[10]; seamK = v[11]; general = v[12] == 1;
        if (sel >= layers.size()) sel = -1;
        dirty = true;
    }
    static void undo() { commit(); if (at > 0) restore(hist.get(--at)); }
    static void redo() { if (at < hist.size() - 1) restore(hist.get(++at)); }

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
    static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v))); }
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
    static int partColour() { return switch (part) { case 0 -> body; case 1 -> collar; case 2, 4 -> right; case 3 -> left; case 5 -> cuff; default -> seam; }; }
    static void paint(int c) {
        switch (part) { case 0 -> body = c; case 1 -> collar = c; case 2 -> right = c; case 3 -> left = c; case 4 -> right = left = c; case 5 -> cuff = c; default -> seam = c; }
        if (part != 6) style = 4;
        dirty = true;
    }
    static <T extends net.minecraft.client.gui.components.AbstractWidget> T add(StickerScreen s, T w) { return s.addRenderableWidget(w); }
    static void chip(StickerScreen s, int x, int y, int w, String t, boolean on, Runnable r) { add(s, new Chip(x, y, w, t, on, 0, () -> { r.run(); dirty = true; s.rebuild(); })); }
    static Slider slide(StickerScreen s, int x, int y, int w, String name, double min, double max, double v, java.util.function.DoubleFunction<String> fmt, java.util.function.DoubleConsumer set) {
        return add(s, new Slider(x, y, w, name, min, max, v, fmt, d -> { set.accept(d); dirty = true; })).accent(RED);
    }
    static String pct(double v) { return Math.round(v * 100) + "%"; }
    static String signed(double v) { long n = Math.round(v * 100); return (n > 0 ? "+" : "") + n; }

    /** The bench on one page: the garment and its picture on the left, how it is cut, its colours and the chosen picture in the middle, how it looks on you and the finishing on the right. */
    static void build(StickerScreen s) {
        if (hist.isEmpty()) commit();
        int x = 158, w = 228, cw = 55, gp = 2;
        // the face being worked on, under it
        String[] faces = {"FRENTE", "ESPALDA", "M. DER.", "M. IZQ."}; int[] fv = {0, 1, 3, 4};
        for (int k = 0; k < 4; k++) { int v = fv[k]; chip(s, CX + k * 33, CY + CH + 4, 32, faces[k], face == v && !general, () -> { face = v; general = false; sel = -1; }); }
        chip(s, CX, CY + CH + 20, CW, general ? "PARA TODA LA PRENDA: SÍ" : "PARA TODA LA PRENDA: NO", general, () -> general = !general);
        // PRENDA
        for (int k = 0; k < 4; k++) { int v = k; chip(s, x + k * (cw + gp), 70, cw, STYLE[k], style == k, () -> preset(v)); }
        for (int k = 0; k < 4; k++) { int v = k; chip(s, x + k * (cw + gp), 86, cw, SLEEVE[k], sleeves == k, () -> sleeves = v); }
        // COLOR: which part, then the palette
        int pw = (w - gp * 6) / 7;
        for (int k = 0; k < 7; k++) { int v = k; chip(s, x + k * (pw + gp), 114, pw, PART[k], part == k, () -> part = v); }
        for (int k = 0; k < COLOURS.length; k++) { int v = k; add(s, new Swatch(x + k * 14, 132, 13, k, partColour() == k, () -> { paint(v); s.rebuild(); })); }
        // IMAGEN: the chosen picture
        Layer l = cur();
        int iy = 160;
        chip(s, x, iy, cw, "+ AGREGAR", false, () -> { java.nio.file.Path p = Pick.file(); if (p != null) add(p); });
        if (l != null) {
            chip(s, x + (cw + gp), iy, cw, "DUPLICAR", false, () -> { Layer c = cur().copy(); c.cx += 0.06f; c.cy += 0.06f; layers.add(c); sel = layers.size() - 1; });
            chip(s, x + (cw + gp) * 2, iy, cw, l.flip ? "ESPEJO: SÍ" : "ESPEJAR", l.flip, () -> cur().flip = !cur().flip);
            chip(s, x + (cw + gp) * 3, iy, cw, "BORRAR", false, () -> { layers.remove(cur()); sel = -1; });
            int sw = (w - 8) / 2, x2 = x + sw + 8, y = iy + 20;
            slide(s, x, y, sw, "TAMAÑO", 0.1, 3, l.size, TeeMaker::pct, v -> cur().size = (float) v);
            slide(s, x2, y, sw, "GIRO", -180, 180, l.rot, v -> Math.round(v) + "°", v -> cur().rot = Math.round(v / 5) * 5f);
            slide(s, x, y + 20, sw, "OPACIDAD", 0, 1, l.op, TeeMaker::pct, v -> cur().op = (float) v);
            slide(s, x2, y + 20, sw, "BRILLO", -1, 1, l.bri, TeeMaker::signed, v -> cur().bri = (float) v);
            slide(s, x, y + 40, sw, "CONTRASTE", -1, 1, l.con, TeeMaker::signed, v -> cur().con = (float) v);
            slide(s, x2, y + 40, sw, "SATURACIÓN", -1, 1, l.sat, TeeMaker::signed, v -> cur().sat = (float) v);
            slide(s, x, y + 60, sw, "QUITAR BLANCO", 0, 100, l.keyW, v -> v < 1 ? "NO" : Math.round(v) + "%", v -> cur().keyW = (int) Math.round(v));
            slide(s, x2, y + 60, sw, "QUITAR NEGRO", 0, 100, l.keyB, v -> v < 1 ? "NO" : Math.round(v) + "%", v -> cur().keyB = (int) Math.round(v));
        }
        if (layers.size() > 1) {   // which picture: the arrows go through them
            chip(s, x + w - 64, 146, 14, "◀", false, () -> sel = Math.floorMod(layers.indexOf(cur()) - 1, layers.size()));
            chip(s, x + w - 14, 146, 14, "▶", false, () -> sel = Math.floorMod(layers.indexOf(cur()) + 1, layers.size()));
        }
        // the right: undo, finishing, name, approve
        int rx = 396, rw = 188, hw = 92;
        add(s, new Chip(rx + rw - 60, 58, 29, "↶", false, 0, () -> { undo(); s.rebuild(); })).active = at > 0;
        add(s, new Chip(rx + rw - 29, 58, 29, "↷", false, 0, () -> { redo(); s.rebuild(); })).active = at < hist.size() - 1;
        slide(s, rx, 208, hw, "COSTURAS", 0, 100, seamK, v -> Math.round(v) + "%", v -> seamK = (int) Math.round(v));
        slide(s, rx + hw + 4, 208, hw, "DESGASTE", 0, 100, wear, v -> Math.round(v) + "%", v -> wear = (int) Math.round(v));
        for (int k = 0; k < 3; k++) { int v = k; chip(s, rx + k * 47, 232, 46, RES[k], res == k, () -> res = v); }
        add(s, new Chip(rx + 141, 232, 47, RAR_SHORT[StickerScreen.Maker.rar], true, StickerScreen.RAR[StickerScreen.Maker.rar], () -> { StickerScreen.Maker.rar = (StickerScreen.Maker.rar + 1) % 4; s.rebuild(); }));
        EditBox name = s.addRenderableWidget(new EditBox(Minecraft.getInstance().font, rx, 250, rw, 16, Component.literal("nombre")));
        name.setMaxLength(24); name.setValue(StickerScreen.Maker.name); name.setHint(Component.literal("nombre de la prenda")); name.setResponder(v -> StickerScreen.Maker.name = v);
        add(s, new Chip(rx, 270, hw, "ES UN: REMERA", false, 0, () -> { StickerScreen.Maker.kind = 0; s.rebuild(); }));
        add(s, new Chip(rx + hw + 4, 270, hw, "EMPEZAR DE NUEVO", false, 0, () -> { layers.clear(); sel = -1; body = 0; sleeves = 1; face = 0; wear = 0; seamK = 50; seam = 3; general = false; preset(0); commit(); s.rebuild(); }));
        s.addRenderableWidget(new NButton(rx, 288, rw, 20, ClientEvents.vt("APROBAR: A LA TIENDA"), b -> approve(), false).primary(RED));
    }
    static final String[] RAR_SHORT = {"COMÚN", "RARO", "ÉPICO", "LEGEND."};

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
        body(g, "arrastrá: mover · rueda: tamaño · ctrl+z: deshacer", CX, CY + CH + 40, alpha(MUTED, a));
        int x = 158;
        label(g, "PRENDA", x, 60, 0.8f, alpha(MUTED, a));
        label(g, "COLOR DE", x, 104, 0.8f, alpha(MUTED, a));
        Layer l = cur();
        label(g, layers.isEmpty() ? "IMAGEN" : "IMAGEN " + (layers.indexOf(l) + 1) + " DE " + layers.size(), x, 150, 0.8f, alpha(MUTED, a));
        if (l == null) body(g, "Agregá una imagen o soltala acá.", x, 184, alpha(SOFT, a));
        label(g, "PUESTA", 400, 62, 0.8f, alpha(MUTED, a));
        label(g, "TERMINACIÓN", 400, 198, 0.8f, alpha(MUTED, a));
        g.fill(392, 58, 393, 310, alpha(LINE, a)); g.fill(152, 58, 153, 310, alpha(LINE, a));
        var mc = Minecraft.getInstance();
        if (mc.player == null || a < 0.5f) return;
        Uniform.preview = TEX; Uniform.previewInfo = new int[]{1, rows(), sleeves == 3 ? 1 : 0};   // your figure, turning, in it
        try { net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, 490, 190, 58, new org.joml.Vector3f(), new org.joml.Quaternionf().rotateZ(3.14159f).rotateY(Util.getMillis() / 1400f), null, mc.player); }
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
