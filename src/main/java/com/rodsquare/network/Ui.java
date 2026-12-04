package com.rodsquare.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Shared NETWORK look: palette, easing and the flat terminal button. */
public final class Ui {
    static final int BG = 0xE6070707, PANEL = 0xFF141414, LINE = 0xFF2E2E2E, BONE = 0xFFD8C8A8, TEXT = 0xFFF4F4F2, MUTED = 0xFF9A9A96,
        CYAN = 0xFF00E5FF, YELLOW = 0xFFFFD23F, GREEN = 0xFF53FC18, RED = 0xFFFF1F3D;

    static float easeOut(float t) { t = Math.min(1, Math.max(0, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    static int alpha(int argb, float a) { return ((int) (((argb >>> 24) & 0xFF) * Math.min(1, Math.max(0, a))) << 24) | (argb & 0xFFFFFF); }

    static void box(GuiGraphics g, int x, int y, int w, int h, int border) {
        g.fill(x, y, x + w, y + h, BG);
        g.renderOutline(x, y, w, h, border);
    }

    /** Flat dark button: yellow edge and lift on hover, red marker when active. */
    static final class NButton extends Button {
        final boolean active;

        NButton(int x, int y, int w, int h, Component label, OnPress press, boolean active) {
            super(x, y, w, h, label, press, DEFAULT_NARRATION);
            this.active = active;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            boolean hot = isHoveredOrFocused();
            g.fill(getX(), getY(), getX() + width, getY() + height, hot ? 0xFF1C1C1C : PANEL);
            g.renderOutline(getX(), getY(), width, height, hot ? YELLOW : LINE);
            if (active) g.fill(getX(), getY(), getX() + 2, getY() + height, RED);
            var font = Minecraft.getInstance().font;
            g.drawString(font, getMessage(), getX() + (active ? 8 : 7), getY() + (height - 8) / 2, hot || active ? TEXT : BONE, false);
        }
    }
}
