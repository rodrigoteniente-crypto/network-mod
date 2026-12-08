package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Your whole figure on the whole window, with everything on it (clothes, backpack, notebook): drag to turn it, the wheel to come closer. */
final class SkinScreen extends Screen {
    float yaw = 0.4f, pitch = 0.1f, zoom = 1, lift;
    final long openedAt = Util.getMillis();

    SkinScreen() { super(Component.literal("TU FIGURA")); }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        float a = easeOut((Util.getMillis() - openedAt) / 250f);
        g.fill(0, 0, width, height, alpha(0xF4070707, a));
        for (int i = 0; i < 3; i++) ring(g, width / 2, Math.round(height * 0.86f + lift), Math.round(height * (0.22f + i * 0.08f) * zoom), Math.round(height * (0.035f + i * 0.012f) * zoom), alpha(RED, (0.6f - i * 0.18f) * a));
        label(g, "TU FIGURA", 16, 14, 1.6f, alpha(TEXT, a));
        body(g, "arrastrá: girar · rueda: acercar · ESC: volver", 16, height - 18, alpha(MUTED, a));
        var mc = minecraft;
        if (mc.player == null || a < 0.4f) return;
        float size = height * 0.4f * zoom;
        Laptop.gui = true;   // with the notebook in hand, as on INICIO
        try {
            g.pose().pushPose();
            g.flush();
            com.mojang.blaze3d.systems.RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);   // (seen from below, parts of you came behind what was drawn before: depth starts afresh)
            g.pose().translate(width / 2f, height * 0.86f + lift, 50 + 3 * size);
            g.pose().scale(size, size, -size);
            g.pose().mulPose(new org.joml.Quaternionf().rotateZ(3.14159f).rotateX(-pitch).rotateY(yaw));
            g.flush();
            com.mojang.blaze3d.systems.RenderSystem.setShaderLights(new org.joml.Vector3f(0.3f, -0.6f, 0.75f).normalize(), new org.joml.Vector3f(-0.9f, -0.15f, -0.4f).normalize());
            var disp = mc.getEntityRenderDispatcher();
            disp.setRenderShadow(false);
            com.mojang.blaze3d.systems.RenderSystem.runAsFancy(() -> disp.render(mc.player, 0, 0, 0, 0f, 1f, g.pose(), g.bufferSource(), 15728880));
            g.flush();
            disp.setRenderShadow(true);
            g.pose().popPose();
        } finally { Laptop.gui = false; com.mojang.blaze3d.platform.Lighting.setupFor3DItems(); }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int b, double dx, double dy) {
        if (b == 1) { lift += (float) dy; return true; }   // right button: up and down, to look at the feet or the head
        yaw += (float) dx * 0.015f;
        pitch = Math.max(-1.2f, Math.min(1.2f, pitch - (float) dy * 0.01f));
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { zoom = Math.max(0.6f, Math.min(3.5f, zoom * (sy > 0 ? 1.1f : 1 / 1.1f))); return true; }

    @Override public void onClose() { RoomScreen.warm = true; minecraft.setScreen(new RoomScreen()); }

    @Override public boolean isPauseScreen() { return false; }
}
