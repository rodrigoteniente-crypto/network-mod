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
 * The admin's shirt maker: a colour, how long the sleeves are (where there is no sleeve, the wearer's own arms show),
 * and as many pictures as wanted on the front and on the back, moved and sized by hand; seen on your own figure as it
 * is made. What it makes is one small picture laid out as the torso and the arms unfolded (6 dots to each of the
 * model's), which is what a shirt is in the shop.
 */
final class TeeMaker {
    static final int S = 6, AW = 40 * S, AH = 16 * S, CX = 16, CY = 62, CW = 132, CH = 198;
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "tee_preview");
    static final int[] COLOURS = {0x121212, 0xF2F2F0, 0xC8102E, 0x6E6E6C, 0x16254A, 0x1F5C36, 0xF2C230, 0x5B2A86, 0xE87DA8, 0x7A4A2A};
    static final String[] COLOUR = {"NEGRO", "BLANCO", "ROJO", "GRIS", "AZUL", "VERDE", "AMARILLO", "VIOLETA", "ROSA", "MARRÓN"}, SLEEVE = {"SIN MANGAS", "CORTAS", "LARGAS"};

    static final class Layer { int[] px; int w, h, face; float cx = 0.5f, cy = 0.35f, size = 0.7f; }

    static final List<Layer> layers = new ArrayList<>();
    static int colour, sleeves = 1, face, sel = -1;
    /** The next picture added covers the whole shirt, repeating, instead of going on one face. */
    static boolean general;
    static boolean dirty = true;
    static DynamicTexture tex;
    static final int[] atlas = new int[AW * AH];

    static void add(java.nio.file.Path p) {
        try {
            Images.Decoded d = Images.decodeRaw(java.nio.file.Files.readAllBytes(p));
            Layer l = new Layer();
            l.px = d.frames()[0]; l.w = d.w(); l.h = d.h(); l.face = general ? 2 : face;
            if (general) { l.cx = 0; l.cy = 0; l.size = 1; }
            layers.add(l);
            sel = layers.size() - 1;
            dirty = true;
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "REMERAS", e.getMessage() == null ? "No se pudo abrir la imagen." : e.getMessage()));
        }
    }

    static void rect(int x0, int y0, int x1, int y1, int c) { for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) atlas[y * AW + x] = c; }

    static void bake() {
        java.util.Arrays.fill(atlas, 0);
        int base = 0xFF000000 | COLOURS[colour], rows = sleeves == 0 ? 0 : sleeves == 1 ? 5 : 12;
        rect(0, 0, 24 * S, 16 * S, base);                                         // the torso, all round
        rect(24 * S, 4 * S, 40 * S, (4 + rows) * S, base);                        // the sleeves, as far down as they go
        if (rows > 0) rect(28 * S, 0, 32 * S, 4 * S, base);                       // the shoulder
        if (rows == 12) rect(32 * S, 0, 36 * S, 4 * S, base);                     // the cuff's end
        for (Layer l : layers) if (l.face == 2) {   // a texture for all of it: front, back, sides and sleeves, wherever there is cloth; its size is how often it repeats
            float step = l.w / (l.size * 8 * S);
            for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) {
                if (atlas[y * AW + x] == 0) continue;
                int s = l.px[Math.floorMod((int) (y * step + l.cy * l.h), l.h) * l.w + Math.floorMod((int) (x * step + l.cx * l.w), l.w)], al = s >>> 24, d = atlas[y * AW + x];
                int r = ((s >> 16 & 255) * al + (d >> 16 & 255) * (255 - al)) / 255, g = ((s >> 8 & 255) * al + (d >> 8 & 255) * (255 - al)) / 255, b = ((s & 255) * al + (d & 255) * (255 - al)) / 255;
                atlas[y * AW + x] = 0xFF000000 | r << 16 | g << 8 | b;
            }
        }
        for (Layer l : layers) {
            if (l.face == 2) continue;
            int fx = (l.face == 0 ? 4 : 16) * S, fy = 4 * S, fw = 8 * S, fh = 12 * S;
            float w = l.size * fw, h = w * l.h / l.w, x0 = fx + l.cx * fw - w / 2, y0 = fy + l.cy * fh - h / 2;
            for (int y = Math.max(fy, (int) y0); y < Math.min(fy + fh, (int) Math.ceil(y0 + h)); y++) for (int x = Math.max(fx, (int) x0); x < Math.min(fx + fw, (int) Math.ceil(x0 + w)); x++) {
                int sx = (int) ((x + 0.5f - x0) / w * l.w), sy = (int) ((y + 0.5f - y0) / h * l.h);
                if (sx < 0 || sy < 0 || sx >= l.w || sy >= l.h) continue;
                int s = l.px[sy * l.w + sx], al = s >>> 24, d = atlas[y * AW + x];
                int r = ((s >> 16 & 255) * al + (d >> 16 & 255) * (255 - al)) / 255, g = ((s >> 8 & 255) * al + (d >> 8 & 255) * (255 - al)) / 255, b = ((s & 255) * al + (d & 255) * (255 - al)) / 255;
                atlas[y * AW + x] = 0xFF000000 | r << 16 | g << 8 | b;
            }
        }
        if (tex == null) { tex = new DynamicTexture(AW, AH, true); Minecraft.getInstance().getTextureManager().register(TEX, tex); }
        NativeImage img = tex.getPixels();
        for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) { int c = atlas[y * AW + x]; img.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16); }
        tex.upload();
        dirty = false;
    }

    static void build(StickerScreen s) {
        int x = 226, y = 62, st = 19;
        s.btn("AGREGAR IMAGEN (O SOLTALA ACÁ)", x, y, 160, () -> { java.nio.file.Path p = Pick.file(); if (p != null) add(p); });
        s.btn("CARA: " + (face == 0 ? "FRENTE" : "ESPALDA"), x, y + st, 160, () -> { face = 1 - face; sel = -1; s.rebuild(); });
        s.btn("COLOR: " + COLOUR[colour], x, y + st * 2, 160, () -> { colour = (colour + 1) % COLOURS.length; dirty = true; s.rebuild(); }).accent(0xFF000000 | COLOURS[colour]);
        s.btn("MANGAS: " + SLEEVE[sleeves], x, y + st * 3, 160, () -> { sleeves = (sleeves + 1) % 3; dirty = true; s.rebuild(); });
        s.btn("BORRAR LA ÚLTIMA", x, y + st * 4, 78, () -> { if (!layers.isEmpty()) { layers.remove(sel >= 0 && sel < layers.size() ? sel : layers.size() - 1); sel = -1; dirty = true; } });   // the chosen one, or the last put on
        s.btn("REINICIAR", x + 82, y + st * 4, 78, () -> { layers.clear(); sel = -1; colour = 0; sleeves = 1; face = 0; dirty = true; s.rebuild(); });
        s.btn(general ? "LA PRÓXIMA: TEXTURA DE TODA LA REMERA" : "LA PRÓXIMA: UNA IMAGEN EN ESTA CARA", x - 20, y + st * 9 + 14, 200, () -> { general = !general; s.rebuild(); });
        s.btn("RAREZA: " + StickerScreen.RAR_NAME[StickerScreen.Maker.rar], x, y + st * 5, 160, () -> { StickerScreen.Maker.rar = (StickerScreen.Maker.rar + 1) % 4; s.rebuild(); }).accent(StickerScreen.RAR[StickerScreen.Maker.rar]);
        EditBox name = s.addRenderableWidget(new EditBox(Minecraft.getInstance().font, x, y + st * 6 + 2, 160, 16, Component.literal("nombre")));
        name.setMaxLength(24); name.setValue(StickerScreen.Maker.name); name.setHint(Component.literal("nombre de la remera")); name.setResponder(v -> StickerScreen.Maker.name = v);
        s.btn("ES UN: REMERA", x, y + st * 7 + 4, 160, () -> { StickerScreen.Maker.kind = 0; s.rebuild(); });
        s.addRenderableWidget(new NButton(x, y + st * 8 + 10, 160, 20, ClientEvents.vt("APROBAR: A LA TIENDA"), b -> approve(), false).primary(RED));
    }

    static boolean over(double mx, double my) { return mx >= CX && mx < CX + CW && my >= CY && my < CY + CH; }

    /** The layer's box on the canvas: {x, y, w, h}. */
    static float[] box(Layer l) { float w = l.size * CW, h = w * l.h / l.w; return new float[]{CX + l.cx * CW - w / 2, CY + l.cy * CH - h / 2, w, h}; }

    static void down(double mx, double my) {
        sel = -1;
        for (int i = layers.size() - 1; i >= 0; i--) { Layer l = layers.get(i); float[] b = box(l); if (l.face == 2 && sel < 0) sel = i;   // (a texture of the whole shirt is under everything: taken when nothing else is there)
            if (l.face == face && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) { sel = i; return; } }
    }

    static void drag(double dx, double dy) { if (sel >= 0 && sel < layers.size()) { Layer l = layers.get(sel); float k = l.face == 2 ? -0.4f : 1; l.cx += (float) dx / CW * k; l.cy += (float) dy / CH * k; dirty = true; } }
    static void wheel(double sy) { if (sel >= 0 && sel < layers.size()) { Layer l = layers.get(sel); l.size = Math.max(0.1f, Math.min(1.6f, l.size * (sy > 0 ? 1.08f : 1 / 1.08f))); dirty = true; } }

    static void draw(GuiGraphics g, StickerScreen s, float a) {
        if (dirty || tex == null) bake();
        g.fill(CX - 1, CY - 1, CX + CW + 1, CY + CH + 1, alpha(LINE, a));
        RenderSystem.enableBlend();
        g.blit(TEX, CX, CY, CW, CH, (face == 0 ? 4 : 16) * S, 4 * S, 8 * S, 12 * S, AW, AH);
        if (sel >= 0 && sel < layers.size() && layers.get(sel).face == face) { float[] b = box(layers.get(sel)); g.renderOutline(Math.round(b[0]), Math.round(b[1]), Math.round(b[2]), Math.round(b[3]), TEXT); }
        body(g, "click: elegir  ·  arrastrar: mover  ·  rueda: tamaño", CX, CY + CH + 6, alpha(MUTED, a));
        body(g, layers.size() + (layers.size() == 1 ? " imagen" : " imágenes") + "  ·  donde no hay manga se ve tu brazo", CX, CY + CH + 18, alpha(MUTED, a));
        label(g, "PUESTA", 400, 64, 1f, alpha(TEXT, a));
        var mc = Minecraft.getInstance();
        if (mc.player == null || a < 0.5f) return;
        Uniform.preview = TEX;   // your figure, turning, in it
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
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "REMERAS", e.getMessage() == null ? "No se pudo guardar la remera." : e.getMessage()));
        }
    }
}
