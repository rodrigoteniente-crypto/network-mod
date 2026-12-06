package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * A made-up map of EL POZO in the colours of a real Minecraft map: water, sand, grass, rock, contour lines and a grid. Drawn where we don't
 * know the real terrain (the spawn list, the tutorials): it reads as a map at a glance. Client only, made once.
 */
final class GenericMap {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("network", "genericmap");
    static final int S = 256;
    static boolean made;
    /** Multiplied into the map: white for the real colours, red for the network under the world. */
    static float[] tint = {1, 1, 1};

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

    static int mix(int a, int b, float t) { return 0xFF000000 | Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t) << 16 | Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t) << 8 | Math.round((a & 255) + ((b & 255) - (a & 255)) * t); }

    static int abgr(int argb) { return (argb & 0xFF00FF00) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16; }

    static void make() {
        made = true;
        NativeImage img = new NativeImage(S, S, false);
        for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
            float h = height(x, y), river = Math.abs(noise(x / 40f, y / 40f, S / 40) - 0.5f);
            int c;
            if (h < 0.44f || river < 0.018f && h < 0.62f) c = h < 0.38f ? 0xFF274A86 : 0xFF3565A8;   // water
            else {
                float t = Math.min(1, (h - 0.44f) / 0.4f);
                c = t < 0.07f ? 0xFFD3C88E : t < 0.6f ? mix(0xFF6AA84A, 0xFF3C7431, t / 0.6f) : mix(0xFF77776E, 0xFFC2C2BA, (t - 0.6f) / 0.4f);   // sand, grass to forest, rock
                if ((h * 18) % 1f < 0.07f) c = mix(c, 0xFF000000, 0.14f);   // contour line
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
        g.setColor(tint[0], tint[1], tint[2], alpha);
        int uw = Math.min(S, Math.max(1, Math.round(w * zoom))), vh = Math.min(S, Math.max(1, Math.round(h * zoom)));
        u = Math.max(0, Math.min(S - uw, u)); v = Math.max(0, Math.min(S - vh, v));   // no texture wrapping: stay inside it
        g.blit(TEX, x, y, w, h, u, v, uw, vh, S, S);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
