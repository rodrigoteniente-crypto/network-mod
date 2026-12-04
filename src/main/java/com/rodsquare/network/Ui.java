package com.rodsquare.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Shared NETWORK look: palette, easing and the flat terminal button. */
public final class Ui {
    static final int BG = 0xE6070707, PANEL = 0xFF141414, LINE = 0xFF2E2E2E, BONE = 0xFFD8C8A8, TEXT = 0xFFF4F4F2, MUTED = 0xFF9A9A96,
        CYAN = 0xFF00E5FF, YELLOW = 0xFFFFD23F, GREEN = 0xFF53FC18, RED = 0xFFFF1F3D;
    /** Liminal menu palette: warm paper walls, ink text, darker accents that read on beige. */
    static final int PAPER = 0xFFE8DFCC, PAPER2 = 0xFFC9BEA6, INK = 0xFF2B2721, DIM = 0xFF8A8170, RULE = 0x552B2721,
        INK_CYAN = 0xFF007C8A, INK_YELLOW = 0xFFA8740A, INK_RED = 0xFFB3122B;

    static float easeOut(float t) { t = Math.min(1, Math.max(0, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    static int alpha(int argb, float a) { return ((int) (((argb >>> 24) & 0xFF) * Math.min(1, Math.max(0, a))) << 24) | (argb & 0xFFFFFF); }

    static void box(GuiGraphics g, int x, int y, int w, int h, int border) {
        g.fill(x, y, x + w, y + h, BG);
        g.renderOutline(x, y, w, h, border);
    }

    /** Flat dark button: yellow edge and lift on hover, red marker when active. */
    static final class NButton extends Button {
        final boolean active;
        net.minecraft.world.item.ItemStack icon = net.minecraft.world.item.ItemStack.EMPTY;

        NButton(int x, int y, int w, int h, Component label, OnPress press, boolean active) {
            super(x, y, w, h, label, press, DEFAULT_NARRATION);
            this.active = active;
        }

        NButton icon(net.minecraft.world.item.Item item) { icon = new net.minecraft.world.item.ItemStack(item); return this; }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            // like a floor button in an empty office: ink block when selected, a rule slides under on hover
            boolean hot = isHoveredOrFocused();
            var font = Minecraft.getInstance().font;
            if (active) g.fill(getX(), getY(), getX() + width, getY() + height, INK);
            else {
                g.renderOutline(getX(), getY(), width, height, hot ? INK : RULE);
                if (hot) g.fill(getX(), getY() + height - 2, getX() + width, getY() + height, INK);
            }
            int tx = getX() + 7;
            if (!icon.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(getX() + 4, getY() + (height - 12) / 2f, 0);
                g.pose().scale(0.75f, 0.75f, 1);
                g.renderItem(icon, 0, 0);
                g.pose().popPose();
                tx += 12;
            }
            g.drawString(font, getMessage(), tx, getY() + (height - 8) / 2, active ? PAPER : INK, false);
        }
    }
}
