package com.rodsquare.network;

import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Shared NETWORK look (the launcher/apps artboards): grain black, flat panels, VT323 labels, one accent per context. */
public final class Ui {
    static final int BG = 0xE6070707, PANEL = 0xFF141414, LINE = 0xFF2E2E2E, BONE = 0xFFD8C8A8, TEXT = 0xFFF4F4F2, MUTED = 0xFF9A9A96,
        CYAN = 0xFF00E5FF, YELLOW = 0xFFFFD23F, GREEN = 0xFF53FC18, RED = 0xFFFF1F3D;
    static final int INK = 0xFF070707, SIDEBAR = 0xFF101010, ACTIVE = 0xFF181818, SOFT = 0xFFC9C9C4;
    /** Liminal palette (kept for the old paper look where still referenced). */
    static final int PAPER = 0xFFE8DFCC, PAPER2 = 0xFFC9BEA6, DIM = 0xFF8A8170, RULE = 0x552B2721,
        INK_CYAN = 0xFF007C8A, INK_YELLOW = 0xFFA8740A, INK_RED = 0xFFB3122B;

    static float easeOut(float t) { t = Math.min(1, Math.max(0, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }
    static float smooth(float t) { t = Math.min(1, Math.max(0, t)); return t * t * (3 - 2 * t); }
    /** Overshoots a little, then settles: for things that pop in. */
    static float back(float t) { t = Math.min(1, Math.max(0, t)); float c = 1.70158f; return 1 + (c + 1) * (float) Math.pow(t - 1, 3) + c * (float) Math.pow(t - 1, 2); }

    static int alpha(int argb, float a) { return ((int) (((argb >>> 24) & 0xFF) * Math.min(1, Math.max(0, a))) << 24) | (argb & 0xFFFFFF); }

    static void box(GuiGraphics g, int x, int y, int w, int h, int border) {
        g.fill(x, y, x + w, y + h, BG);
        g.renderOutline(x, y, w, h, border);
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h, float a) {
        g.fill(x, y, x + w, y + h, alpha(PANEL, a));
        g.renderOutline(x, y, w, h, alpha(LINE, a));
    }

    static void label(GuiGraphics g, String s, int x, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(Minecraft.getInstance().font, ClientEvents.vt(s), 0, 0, color, false);
        g.pose().popPose();
    }

    static void body(GuiGraphics g, String s, int x, int y, int color) { g.drawString(Minecraft.getInstance().font, ClientEvents.mono(s), x, y, color, false); }

    static int width(String s, float scale) { return Math.round(Minecraft.getInstance().font.width(ClientEvents.vt(s)) * scale); }

    static void click() {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.3f, 0.35f));
    }

    /** Flat dark button. Active: red square marker and lifted background. Primary: filled accent, black text. */
    static Object hot;

    static class NButton extends Button {
        final boolean on;
        boolean primary;
        int accent = RED;
        net.minecraft.world.item.ItemStack icon = net.minecraft.world.item.ItemStack.EMPTY;

        NButton(int x, int y, int w, int h, Component label, OnPress press, boolean active) {
            super(x, y, w, h, label, press, DEFAULT_NARRATION);
            this.on = active;
        }

        NButton icon(net.minecraft.world.item.Item item) { icon = new net.minecraft.world.item.ItemStack(item); return this; }
        NButton primary(int color) { primary = true; accent = color; return this; }
        NButton accent(int color) { accent = color; return this; }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (isHovered() && active && hot != this) { hot = this; Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HAT.value(), 1.9f, 0.25f)); }   // a dry tick as the mouse reaches a button
            else if (!isHovered() && hot == this) hot = null;
            boolean hot = isHoveredOrFocused() && isActive();
            var font = Minecraft.getInstance().font;
            int x = getX(), y = getY();
            float A = this.alpha;   // fades with the screen that owns it
            if (A <= 0.01f) return;
            if (primary) {
                g.fill(x, y, x + width, y + height, alpha(isActive() ? (hot ? accent : alpha(accent, 0.88f)) : 0xFF2E2E2E, A));
                if (hot) g.renderOutline(x - 1, y - 1, width + 2, height + 2, alpha(TEXT, A));
            } else if (on) {
                g.fill(x, y, x + width, y + height, alpha(ACTIVE, A));
                g.fill(x + 3, y + height / 2 - 2, x + 7, y + height / 2 + 2, alpha(accent, A));
            } else {
                g.fill(x, y, x + width, y + height, alpha(hot ? ACTIVE : alpha(PANEL, 0.9f), A));
                g.renderOutline(x, y, width, height, alpha(hot ? accent : LINE, A));
            }
            int tx = x + (on && !primary ? 11 : 7);
            if (!icon.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(tx - 3, y + (height - 12) / 2f, 0);
                g.pose().scale(0.75f, 0.75f, 1);
                g.renderItem(icon, 0, 0);
                g.pose().popPose();
                tx += 11;
            }
            int color = primary ? INK : !isActive() ? MUTED : hot || on ? TEXT : SOFT;
            if (primary || width > font.width(getMessage()) + 30 && icon.isEmpty() && !on) {   // centered labels on wide action buttons
                int cw = font.width(getMessage());
                if (primary || icon.isEmpty()) tx = x + (width - cw) / 2;
            }
            g.drawString(font, getMessage(), tx, y + (height - 8) / 2 + 1, alpha(color, A), false);
        }
    }

    /** Horizontal slider: a 1 px rule, an accent fill and a square knob. */
    static class Slider extends AbstractWidget {
        final String name;
        final double min, max;
        double value;
        final DoubleConsumer onChange;
        final java.util.function.DoubleFunction<String> fmt;
        int accent = BONE;

        Slider(int x, int y, int w, String name, double min, double max, double value, java.util.function.DoubleFunction<String> fmt, DoubleConsumer onChange) {
            super(x, y, w, 20, Component.literal(name));
            this.name = name; this.min = min; this.max = max; this.value = value; this.fmt = fmt; this.onChange = onChange;
        }

        Slider accent(int c) { accent = c; return this; }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            var font = Minecraft.getInstance().font;
            int x = getX(), y = getY();
            g.drawString(font, ClientEvents.vt(name), x, y, isHoveredOrFocused() ? TEXT : SOFT, false);
            String v = fmt.apply(value);
            g.drawString(font, ClientEvents.vt(v), x + width - font.width(ClientEvents.vt(v)), y, MUTED, false);
            int ry = y + 14;
            g.fill(x, ry, x + width, ry + 1, LINE);
            int kx = x + (int) Math.round((value - min) / (max - min) * (width - 5));
            g.fill(x, ry, kx + 2, ry + 1, accent);
            g.fill(kx, ry - 2, kx + 5, ry + 3, isHoveredOrFocused() ? TEXT : accent);
        }

        void set(double mx) {
            double v = min + Math.max(0, Math.min(1, (mx - getX()) / (double) (width - 5))) * (max - min);
            if (v != value) { value = v; onChange.accept(v); }
        }

        @Override public void onClick(double mx, double my) { set(mx); }
        @Override protected void onDrag(double mx, double my, double dx, double dy) { set(mx); }
        @Override protected void updateWidgetNarration(NarrationElementOutput n) { defaultButtonNarrationText(n); }
    }

    /** On/off switch row. */
    static class Toggle extends AbstractWidget {
        boolean on;
        final Consumer<Boolean> onChange;

        Toggle(int x, int y, int w, String name, boolean on, Consumer<Boolean> onChange) {
            super(x, y, w, 14, Component.literal(name));
            this.on = on; this.onChange = onChange;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            var font = Minecraft.getInstance().font;
            int x = getX(), y = getY();
            g.drawString(font, ClientEvents.vt(getMessage().getString()), x, y + 3, isHoveredOrFocused() ? TEXT : SOFT, false);
            int sx = x + width - 22;
            g.fill(sx, y + 2, sx + 22, y + 12, on ? alpha(GREEN, 0.25f) : PANEL);
            g.renderOutline(sx, y + 2, 22, 10, on ? GREEN : LINE);
            int kx = on ? sx + 13 : sx + 2;
            g.fill(kx, y + 4, kx + 7, y + 10, on ? GREEN : MUTED);
        }

        @Override public void onClick(double mx, double my) { on = !on; onChange.accept(on); click(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput n) { defaultButtonNarrationText(n); }
    }
}
