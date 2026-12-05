package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * A made-up map of EL POZO in its black-and-red look: land, water, contour lines and a grid. Drawn where we don't
 * know the real terrain (the spawn list, the tutorials): it reads as a map at a glance. Client only, made once.
 */
final class GenericMap {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "genericmap");
    static final int S = 256;
    static boolean made;

    static float hash(int x, int y) { int h = x * 374761393 + y * 668265263; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f; }

    /** Smooth value noise, tiling every `period` cells so the texture repeats without seams. */
    static float noise(float x, float y, int period) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        float a = hash(Math.floorMod(x0, period), Math.floorMod(y0, period)), b = hash(Math.floorMod(x0 + 1, period), Math.floorMod(y0, period));
        float c = hash(Math.floorMod(x0, period), Math.floorMod(y0 + 1, period)), d = hash(Math.floorMod(x0 + 1, period), Math.floorMod(y0 + 1, period));
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
    }

    static float height(int x, int y) {
        float h = 0, amp = 0.55f, sum = 0;
        for (int o = 0; o < 4; o++) {
            int period = 4 << o;
            h += noise(x / (float) S * period, y / (float) S * period, period) * amp;
            sum += amp; amp *= 0.5f;
        }
        return h / sum;
    }

    static int abgr(int argb) { return (argb & 0xFF00FF00) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16; }

    static void make() {
        made = true;
        NativeImage img = new NativeImage(S, S, false);
        for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
            float h = height(x, y), river = Math.abs(noise(x / 40f, y / 40f, S / 40) - 0.5f);
            int c;
            if (h < 0.44f || river < 0.018f && h < 0.62f) c = 0xFF0D0204;   // water: almost black
            else {
                float t = Math.min(1, (h - 0.44f) / 0.4f);
                int r = Math.round(18 + t * 120), g = Math.round(4 + t * t * 10), b = Math.round(7 + t * t * 14);
                c = 0xFF000000 | r << 16 | g << 8 | b;
                float band = (h * 18) % 1f;
                if (band < 0.07f) c = 0xFF000000 | Math.min(255, r + 70) << 16 | (g + 12) << 8 | (b + 18);   // contour line
                if (hash(x / 3, y / 3) > 0.985f) c = 0xFF000000 | 200 << 16 | 40 << 8 | 50;   // a few red specks: places
            }
            if (x % 32 == 0 || y % 32 == 0) c = 0xFF000000 | Math.min(255, (c >> 16 & 255) + 14) << 16 | Math.min(255, (c >> 8 & 255) + 10) << 8 | Math.min(255, (c & 255) + 12);
            img.setPixelRGBA(x, y, abgr(c));
        }
        Minecraft.getInstance().getTextureManager().register(TEX, new DynamicTexture(img));
    }

    /** Fills the rectangle with the map, `zoom` texture pixels per screen pixel, offset by (u, v). */
    static void draw(GuiGraphics g, int x, int y, int w, int h, float u, float v, float zoom, float alpha) {
        if (!made) make();
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, alpha);
        int uw = Math.min(S, Math.max(1, Math.round(w * zoom))), vh = Math.min(S, Math.max(1, Math.round(h * zoom)));
        u = Math.max(0, Math.min(S - uw, u)); v = Math.max(0, Math.min(S - vh, v));   // no texture wrapping: stay inside it
        g.blit(TEX, x, y, w, h, u, v, uw, vh, S, S);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
