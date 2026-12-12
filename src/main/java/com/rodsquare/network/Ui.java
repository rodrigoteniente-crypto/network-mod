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
        CYAN = 0xFF00E5FF, YELLOW = 0xFFFFD23F, GREEN = 0xFF53FC18;
    /** The interface's accent: red unless you chose another in PERSONALIZACIÓN. */
    static int RED = Settings.accent;
    /** Red that stays red whatever colour you pick: deaths, what was lost. */
    static final int DANGER = 0xFFFF1F3D;
    /** Your colour: the notebook's keys, the interface's accent, the HUD's, the logo's. */
    /** A capsule: a pill lying down, its left half in its colour and the right one white, a gleam along the top. */
    static void pill(GuiGraphics g, float cx, float cy, int len, int r, int col, float a) {
        int x0 = Math.round(cx - len / 2f), x1 = Math.round(cx + len / 2f), y0 = Math.round(cy);
        int c = 0xFF000000 | col, mid = Math.round(cx);
        for (int dy = -r; dy <= r; dy++) {
            int w = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
            int l = x0 + r - w, rr = x1 - r + w;
            float shade = 1 - 0.35f * Math.max(0, dy) / r;   // darker towards the bottom
            g.fill(l, y0 + dy, mid, y0 + dy + 1, alpha(NbStyle.dark(c, shade), a));
            g.fill(mid, y0 + dy, rr, y0 + dy + 1, alpha(NbStyle.dark(0xFFF2F4F4, shade), a));
            g.fill(l - 1, y0 + dy, l, y0 + dy + 1, alpha(0xFF050505, a)); g.fill(rr, y0 + dy, rr + 1, y0 + dy + 1, alpha(0xFF050505, a));
            if (dy == -r || dy == r) g.fill(l, y0 + dy + (dy < 0 ? -1 : 1), rr, y0 + dy + (dy < 0 ? 0 : 2), alpha(0xFF050505, a));
        }
        g.fill(mid, y0 - r, mid + 1, y0 + r + 1, alpha(0xFF050505, a));   // where the halves meet
        g.fill(x0 + r, y0 - r + 2, x1 - r - 2, y0 - r + 3, alpha(0x99FFFFFF, a));   // the gleam
    }
    /** Light enough that white text on it is hard to read (cyan, green, yellow, white): black text on it. */
    static boolean light(int c) { return ((c >> 16 & 255) * 299 + (c >> 8 & 255) * 587 + (c & 255) * 114) / 1000 > 140; }
    static void accent(int col) { col |= 0xFF000000; Settings.keys = Settings.accent = col; RED = col; NHud.RED = col; Settings.save(); }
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
        if ((color >>> 24) < 4) return;   // the font would draw it solid
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(Minecraft.getInstance().font, ClientEvents.vt(s), 0, 0, color, false);
        g.pose().popPose();
    }

    static void body(GuiGraphics g, String s, int x, int y, int color) { if ((color >>> 24) >= 4) g.drawString(Minecraft.getInstance().font, ClientEvents.mono(s), x, y, color, false); }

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

        /** The label's size on a big primary button. */
        float ts = 1;
        NButton big(float s) { ts = s; return this; }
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
            int color = primary ? (isActive() && !light(accent) ? 0xFFFFFFFF : INK) : !isActive() ? MUTED : hot || on ? TEXT : SOFT;
            if (primary || width > font.width(getMessage()) + 30 && icon.isEmpty() && !on) {   // centered labels on wide action buttons
                int cw = font.width(getMessage());
                if (primary || icon.isEmpty()) tx = x + (width - cw) / 2;
            }
            if (ts != 1 && primary) {   // a big word in the middle of a big button
                g.pose().pushPose();
                g.pose().translate(x + (width - font.width(getMessage()) * ts) / 2f + (icon.isEmpty() ? 0 : 6), y + height / 2f - 4.5f * ts, 0);
                g.pose().scale(ts, ts, 1);
                g.drawString(font, getMessage(), 0, 0, alpha(color, A), false);
                g.pose().popPose();
            } else g.drawString(font, getMessage(), tx, y + (height - 8) / 2, alpha(color, A), false);   // (this font sits low: a pixel up puts it in the middle)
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

    // ------------------------------------------------------------------ the notebook's look

    /** A header tab: the chosen one is a white block with black letters, the others plain words. */
    static class Tab extends Button {
        final boolean on;
        final float scale;
        boolean hover;
        int color = MUTED;
        /** Turns into the white block under the mouse too (the big list of the ESC menu). */
        Tab hover() { hover = true; return this; }
        Tab color(int c) { color = c; return this; }
        /** Which tab was last the marked one on each row, and since when: the new one comes in with a little move. */
        static final java.util.Map<Integer, String> LAST = new java.util.HashMap<>();
        static final java.util.Map<Integer, Long> SINCE = new java.util.HashMap<>();
        Tab(int x, int y, String label, float scale, boolean on, OnPress press) { this(x, y, label, scale, on, 10, press); }
        Tab(int x, int y, String label, float scale, boolean on, int pad, OnPress press) {
            super(x, y, Math.round(Minecraft.getInstance().font.width(ClientEvents.vt(label)) * scale) + pad, Math.round(9 * scale) + 5, ClientEvents.vt(label), press, DEFAULT_NARRATION);
            this.on = on; this.scale = scale; this.pad = pad;
            if (on && !label.equals(LAST.put(y, label))) SINCE.put(y, net.minecraft.Util.getMillis());
        }
        final int pad;
        /** A red dot at its corner, beating (someone is live). */
        boolean dot;
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            float A = this.alpha;
            if (A <= 0.01f) return;
            boolean hot = isHoveredOrFocused() && active, block = on || hover && hot;
            float in = on ? easeOut((net.minecraft.Util.getMillis() - SINCE.getOrDefault(getY(), 0L)) / 220f) : 1;   // just chosen: its block opens from the middle and its letters settle from below
            int half = Math.round(width / 2f * in);
            if (block) g.fill(getX() + width / 2 - half, getY(), getX() + width / 2 + half + (width & 1), getY() + height, alpha(TEXT, A));
            g.pose().pushPose();
            g.pose().translate(getX() + pad / 2f, getY() + 3 + (1 - in) * 4, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(Minecraft.getInstance().font, getMessage(), 0, 0, alpha(block ? INK : !active ? 0xFF4A4A48 : hot ? TEXT : color, A), false);
            g.pose().popPose();
            if (dot) {   // a beat every second: the dot, and a ring that opens and fades
                float ph = (net.minecraft.Util.getMillis() % 1000) / 1000f;
                int dx = getX() + width - 2, dy = getY() - 1, r = Math.round(1 + ph * 3);
                g.renderOutline(dx - r, dy - r, 2 * r + 2, 2 * r + 2, alpha(0xFFFF1F3D, (1 - ph) * 0.8f * A));
                g.fill(dx - 1, dy - 1, dx + 3, dy + 3, alpha(0xFFFF1F3D, A));
            }
        }
        @Override public void onClick(double mx, double my) { soft(); super.onClick(mx, my); }
    }
    /** A tab's click: softer and lower than a button's. */
    static void soft() {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.WOODEN_BUTTON_CLICK_ON, 1.5f, 0.18f));
    }

    /** Little drawings made of squares ('#'), for places where an item's icon would say the wrong thing. */
    static final String[] PC = {"............", ".##########.", ".#........#.", ".#........#.", ".#........#.", ".#........#.", ".##########.", "............", "############", "#.########.#", "############"},
        HELM = {"...######...", "..########..", ".##########.", ".##########.", ".###....###.", ".##......##.", ".##......##.", ".##......##."},
        CHEST = {".##......##.", "####....####", "############", "############", ".##########.", ".##########.", ".##########.", ".##########.", ".##########.", ".##########."},
        LEGS = {"..########..", "..########..", "..########..", "..###..###..", "..###..###..", "..###..###..", "..###..###..", "..###..###..", "..###..###..", "..###..###.."},
        BOOTS = {"..###..###..", "..###..###..", "..###..###..", "..###..###..", "..###..###..", ".####..####.", "#####..#####", "#####..#####"},
        CAP = {"...######...", "..########..", ".##########.", ".##########.", "############"},
        SHIRT = {"..###..###..", ".##########.", "############", "##.######.##", "#..######..#", "...######...", "...######...", "...######...", "...######...", "...######..."},
        HAND = {".....##.....", "..##.##.##..", "..##.##.##..", "..##.##.##.#", "..########.#", "#.##########", "############", ".##########.", ".##########.", "..########.."};

    static void bitmap(GuiGraphics g, String[] rows, int x, int y, int px, int color) {
        for (int r = 0; r < rows.length; r++) for (int c = 0; c < rows[r].length(); c++) {
            if (rows[r].charAt(c) != '#') continue;
            int e = c;
            while (e + 1 < rows[r].length() && rows[r].charAt(e + 1) == '#') e++;
            g.fill(x + c * px, y + r * px, x + (e + 1) * px, y + (r + 1) * px, color);
            c = e;
        }
    }

    /** Two brackets on a box: top left and bottom right. */
    static void corners(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + 9, y + 1, color); g.fill(x, y, x + 1, y + 9, color);
        g.fill(x + w - 9, y + h - 1, x + w, y + h, color); g.fill(x + w - 1, y + h - 9, x + w, y + h, color);
    }

    /** A flat ring, as seen from a little above. */
    static void ring(GuiGraphics g, int cx, int cy, int rx, int ry, int color) {
        for (int i = 0; i < 96; i++) {
            double a = i * Math.PI / 48;
            int px = cx + (int) Math.round(Math.cos(a) * rx), py = cy + (int) Math.round(Math.sin(a) * ry);
            g.fill(px, py, px + 2, py + 1, color);
        }
    }

    /** A straight 1-unit line between two points. */
    static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int n = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= n; i++) {
            int x = x0 + Math.round((x1 - x0) * i / (float) n), y = y0 + Math.round((y1 - y0) * i / (float) n);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    /** A card: dark panel, thin outline, the two brackets. */
    static void card(GuiGraphics g, int x, int y, int w, int h, float a) {
        g.fill(x, y, x + w, y + h, alpha(0xFF101010, a));
        g.renderOutline(x, y, w, h, alpha(LINE, a));
        corners(g, x, y, w, h, alpha(TEXT, a));
    }
}
