package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Replaces the death screen: a white tunnel rushes at you, then you respawn in the city. */
public class TunnelScreen extends Screen {
    final long start = Util.getMillis();
    boolean sent;

    TunnelScreen() { super(Component.literal("")); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long t = Util.getMillis() - start;
        int W = width, H = height, cx = W / 2, cy = H / 2;
        g.fill(0, 0, W, H, 0xFF070707);
        float speed = Math.min(1, t / 1500f);
        // square rings (the "pozo") flying outward, getting whiter and faster
        for (int i = 0; i < 14; i++) {
            float phase = ((t / (900f - 500 * speed)) + i / 14f) % 1f;
            float r = (float) Math.pow(phase, 2.2) * Math.max(W, H) * 0.8f;
            int a = (int) (255 * Math.min(1, phase * 1.6f) * (0.35f + 0.65f * speed));
            int th = Math.max(1, Math.round(r / 40));
            int col = (a << 24) | 0xF4F4F2;
            g.fill(cx - (int) r, cy - (int) r, cx + (int) r, cy - (int) r + th, col);
            g.fill(cx - (int) r, cy + (int) r - th, cx + (int) r, cy + (int) r, col);
            g.fill(cx - (int) r, cy - (int) r, cx - (int) r + th, cy + (int) r, col);
            g.fill(cx + (int) r - th, cy - (int) r, cx + (int) r, cy + (int) r, col);
        }
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFFFF1F3D);
        if (t > 1900) {   // white-out
            int a = (int) Math.min(255, (t - 1900) / 700f * 255);
            g.fill(0, 0, W, H, (a << 24) | 0xF4F4F2);
        }
        if (t < 1600) {
            Component c = ClientEvents.vt("VOLVIENDO A LA CIUDAD");
            g.pose().pushPose();
            g.pose().translate(cx, cy + 40, 0);
            g.pose().scale(2, 2, 1);
            g.drawString(font, c, -font.width(c) / 2, 0, 0xFFF4F4F2, false);
            g.pose().popPose();
        }
        if (t > 2600 && !sent && minecraft.player != null) { sent = true; minecraft.player.respawn(); minecraft.setScreen(null); }
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
