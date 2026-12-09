package com.rodsquare.network;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** The two halves of the title, shown one after the other: "RODSQUARE.ONLINE PRESENTA:" and then NETWORK. */
final class Brand {
    static final ResourceLocation NETWORK = ResourceLocation.fromNamespaceAndPath("network", "textures/network.png");
    static final int NW = 599, NH = 114;
    static final ResourceLocation TINTED = ResourceLocation.fromNamespaceAndPath("network", "network_logo_dyn");
    static int tintedFor;
    /** The wordmark with its red in your colour (painted again when you change it). */
    static ResourceLocation logo() {
        if (true) return NETWORK;   // (asked: the logo stays red whatever colour you pick)
        if (tintedFor == Ui.RED) return TINTED;
        try (var in = Minecraft.getInstance().getResourceManager().open(NETWORK)) {
            var img = com.mojang.blaze3d.platform.NativeImage.read(in);
            int c = Ui.RED, abgr = (c & 0xFF) << 16 | c & 0xFF00 | c >> 16 & 0xFF;
            for (int x = 0; x < img.getWidth(); x++) for (int y = 0; y < img.getHeight(); y++) {
                int p = img.getPixelRGBA(x, y), r = p & 255, gr = p >> 8 & 255, b = p >> 16 & 255;
                if (r > 150 && gr < 110 && b < 120) img.setPixelRGBA(x, y, p & 0xFF000000 | abgr);   // the red ones
            }
            Minecraft.getInstance().getTextureManager().register(TINTED, new net.minecraft.client.renderer.texture.DynamicTexture(img));
            tintedFor = Ui.RED;
            return TINTED;
        } catch (Exception e) { return NETWORK; }
    }

    /** RODSQUARE, then .ONLINE in a white box (the brand's mark), then PRESENTA: in white. Centred on cx. */
    static void presenta(GuiGraphics g, float cx, float y, float scale, float alpha, float spread) {
        if (alpha <= 0.03f) return;   // (under 4/255 the font draws it solid: one frame of it flashed)
        var font = Minecraft.getInstance().font;
        String a = "RODSQUARE", b = ".ONLINE", c = "PRESENTA:";
        float wa = font.width(ClientEvents.vt(a)) + spread * a.length(), wb = font.width(ClientEvents.vt(b)) + 6, gap = 5;
        float total = (wa + 2 + wb + gap + font.width(ClientEvents.vt(c))) * scale;
        g.pose().pushPose();
        g.pose().translate(cx - total / 2, y, 0);
        g.pose().scale(scale, scale, 1);
        float x = 0;
        for (char ch : a.toCharArray()) {   // letter by letter so the line can open up
            String s = String.valueOf(ch);
            g.drawString(font, ClientEvents.vt(s), Math.round(x), 0, Ui.alpha(0xFFF4F4F2, alpha), false);
            x += font.width(ClientEvents.vt(s)) + spread;
        }
        x += 2;
        g.fill(Math.round(x), -2, Math.round(x + wb), 10, Ui.alpha(0xFFF4F4F2, alpha));
        g.drawString(font, ClientEvents.vt(b), Math.round(x) + 3, 0, Ui.alpha(0xFF070707, alpha), false);
        g.drawString(font, ClientEvents.vt(c), Math.round(x + wb + gap), 0, Ui.alpha(0xFFF4F4F2, alpha), false);
        g.pose().popPose();
    }

    static float presentaWidth(float scale) {
        var font = Minecraft.getInstance().font;
        return (font.width(ClientEvents.vt("RODSQUARE")) + 2 + font.width(ClientEvents.vt(".ONLINE")) + 6 + 5 + font.width(ClientEvents.vt("PRESENTA:"))) * scale;
    }

    /** The NETWORK wordmark, w pixels wide, centred on cx; a few horizontal slices slip sideways while it lands. */
    static void network(GuiGraphics g, float cx, float y, float w, float alpha, float glitch) {
        if (alpha <= 0.03f) return;   // (under 4/255 the font draws it solid: one frame of it flashed)
        float h = w * NH / NW;
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, alpha);
        if (glitch <= 0.01f) g.blit(logo(), Math.round(cx - w / 2), Math.round(y), Math.round(w), Math.round(h), 0, 0, NW, NH, NW, NH);
        else {
            int slices = 6;
            for (int i = 0; i < slices; i++) {
                float v0 = NH * i / (float) slices, v1 = NH * (i + 1) / (float) slices;
                int off = Math.round((float) Math.sin(i * 12.9898 + System.nanoTime() / 4e7) * glitch * w * 0.03f);
                int sy = Math.round(y + h * i / slices), sh = Math.round(y + h * (i + 1) / slices) - sy;
                g.blit(logo(), Math.round(cx - w / 2) + off, sy, Math.round(w), sh, 0, v0, NW, Math.round(v1 - v0), NW, NH);
            }
        }
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
