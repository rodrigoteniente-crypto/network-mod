package com.rodsquare.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static com.rodsquare.network.Ui.*;

/**
 * Entering EL POZO: every way in you've earned. The start of the pozo plus each terminal you discovered,
 * favourite first, plotted on a radar around the world spawn. Click to go; the star picks the favourite.
 */
public class SpawnScreen extends Screen {
    /** start: the start of the pozo (its key can't tell: a terminal's key can be 0 too). */
    record Spot(long key, int num, int x, int z, boolean fav, boolean start) {}

    final List<Spot> spots = new ArrayList<>();
    final long openedAt = Util.getMillis();
    int hover = -1, scroll;
    boolean chosen;

    SpawnScreen(JsonArray list) {
        super(Component.literal("EL EXTERIOR"));
        for (var e : list) {
            JsonObject o = e.getAsJsonObject();
            spots.add(new Spot(NetClient.l(o, "key", 0), NetClient.i(o, "num", 0), NetClient.i(o, "x", 0), NetClient.i(o, "z", 0), NetClient.b(o, "fav"), NetClient.b(o, "start")));
        }
    }

    int cardX() { return 24; }
    int cardY(int i) { return 94 + (i - scroll) * 34; }
    int cardW() { return Math.min(300, width / 2 - 24); }
    int visible() { return Math.max(1, (height - 92 - 40) / 34); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        float in = easeOut((now - openedAt) / 380f);
        g.fill(0, 0, width, height, alpha(0xF0070707, in));
        Loading.grain(g, width, height, 0.5f * in);
        int slide = Math.round((1 - in) * -14);
        label(g, "VIAJAR AL EXTERIOR", 24 + slide, 22, 3f, alpha(BONE, in));
        label(g, "ELEGÍ DÓNDE APARECER", 24 + slide, 52, 1f, alpha(SOFT, in));
        body(g, "Cada terminal que descubrís queda acá.", 24 + slide, 66, alpha(MUTED, in));
        body(g, "Lo que juntes queda SIN GUARDAR hasta tu casa.", 24 + slide, 76, alpha(MUTED, in));
        hover = -1;
        int end = Math.min(spots.size(), scroll + visible());
        for (int i = scroll; i < end; i++) {
            Spot s = spots.get(i);
            int x = cardX() + slide, y = cardY(i), w = cardW(), h = 30;
            float ci = easeOut((now - openedAt - i * 45L) / 300f);
            x += Math.round((1 - ci) * -20);
            boolean hot = mx >= x && mx < x + w && my >= y && my < y + h;
            if (hot) hover = i;
            g.fill(x, y, x + w, y + h, alpha(hot ? ACTIVE : PANEL, ci));
            g.renderOutline(x, y, w, h, alpha(hot ? BONE : LINE, ci));
            if (hot) g.fill(x, y, x + 3, y + h, BONE);
            // the icon: pozo mark for the start, a little monitor for terminals
            if (s.start()) Loading.pozo(g, x + 15, y + 15, 16, alpha(TEXT, ci), alpha(RED, ci), 0.5f);
            else monitor(g, x + 8, y + 8, alpha(hot ? BONE : SOFT, ci));
            label(g, s.start() ? "INICIO" : "TERMINAL #" + s.num(), x + 30, y + 5, 1.3f, alpha(TEXT, ci));
            int dist = (int) Math.round(Math.hypot(s.x() - spots.get(0).x(), s.z() - spots.get(0).z()));
            body(g, s.x() + ", " + s.z() + (s.start() ? "  ·  spawn del mundo" : "  ·  a " + dist + " m del inicio"), x + 30, y + 19, alpha(MUTED, ci));
            if (!s.start()) {   // favourite star
                boolean sh = mx >= x + w - 22 && mx < x + w - 4 && my >= y + 6 && my < y + 24;
                label(g, s.fav() ? "★" : "☆", x + w - 18, y + 9, 1.4f, alpha(s.fav() ? YELLOW : sh ? TEXT : MUTED, ci));
            }
        }
        if (spots.size() > visible()) body(g, "Rueda: más terminales (" + (scroll + 1) + "–" + end + " de " + spots.size() + ")", 24, height - 52, MUTED);
        radar(g, now, in);
        label(g, "[ESC] CERRAR", 24, height - 22, 1f, alpha(MUTED, in));
        String found = (spots.size() - 1) + (spots.size() - 1 == 1 ? " TERMINAL DESCUBIERTA" : " TERMINALES DESCUBIERTAS");
        label(g, found, width - 24 - width(found, 1), height - 22, 1f, alpha(BONE, in));
    }

    static void monitor(GuiGraphics g, int x, int y, int c) {
        g.renderOutline(x, y, 14, 10, c);
        g.fill(x + 2, y + 2, x + 12, y + 8, alpha(c, 0.35f));
        g.fill(x + 6, y + 10, x + 8, y + 12, c);
        g.fill(x + 3, y + 12, x + 11, y + 13, c);
    }

    /** Terminals plotted around the start of the pozo; the hovered one lights up. */
    void radar(GuiGraphics g, long now, float in) {
        int size = Math.min(height - 120, width / 2 - 60);
        if (size < 80) return;
        int x0 = width - 24 - size, y0 = 60, cx = x0 + size / 2, cy = y0 + size / 2;
        g.fill(x0, y0, x0 + size, y0 + size, alpha(0xFF0B0B0B, in));
        // what EL POZO looks like from above (made up where we don't know it yet), slowly drifting
        float drift = (now % 120000) / 120000f * 40;
        GenericMap.tint = new float[]{1f, 0.16f, 0.2f};   // seen from below: the network under the world is red
        GenericMap.draw(g, x0, y0, size, size, 30 + drift, 40, 180f / size, 0.85f * in);
        GenericMap.tint = new float[]{1, 1, 1};
        g.fill(x0, y0, x0 + size, y0 + size, alpha(0x88070707, in));
        g.renderOutline(x0, y0, size, size, alpha(LINE, in));
        for (int r = 1; r <= 3; r++) { int rr = size / 2 * r / 3; g.renderOutline(cx - rr, cy - rr, rr * 2, rr * 2, alpha(0x22F4F4F2, in)); }
        double sweep = (now % 4000) / 4000.0 * Math.PI * 2;
        for (int i = 0; i < size / 2; i += 2) g.fill(cx + (int) (Math.cos(sweep) * i), cy + (int) (Math.sin(sweep) * i), cx + (int) (Math.cos(sweep) * i) + 1, cy + (int) (Math.sin(sweep) * i) + 1, alpha(BONE, 0.5f * in));
        double far = 64;
        Spot o = spots.get(0);
        for (Spot s : spots) far = Math.max(far, Math.max(Math.abs(s.x() - o.x()), Math.abs(s.z() - o.z())) * 1.15);
        for (int i = 1; i < spots.size(); i++) {   // the tunnels: a line grows from the start to each terminal, light runs along it
            Spot s = spots.get(i);
            int px = cx + (int) Math.round((s.x() - o.x()) / far * (size / 2 - 6)), py = cy + (int) Math.round((s.z() - o.z()) / far * (size / 2 - 6));
            float grow = Ui.easeOut((now - openedAt - 300 - i * 180) / 700f), run = ((now + i * 400) % 1600) / 1600f;
            int n = Math.max(2, (int) Math.hypot(px - cx, py - cy));
            for (int q = 0; q < n * grow; q++) {
                float f = q / (float) n; boolean elbow = f < 0.5f;   // right-angle route, like a metro map
                int lx = elbow ? cx + Math.round((px - cx) * f * 2) : px, ly = elbow ? cy : cy + Math.round((py - cy) * (f - 0.5f) * 2);
                float glow = Math.max(0, 1 - Math.abs(f - run) * 8);
                g.fill(lx, ly, lx + 1, ly + 1, alpha(glow > 0 ? TEXT : RED, in * (0.55f + 0.45f * glow)));
                if (glow > 0.6f) g.fill(lx - 1, ly - 1, lx + 2, ly + 2, alpha(RED, in * 0.6f));
            }
        }
        for (int i = 0; i < spots.size(); i++) {
            Spot s = spots.get(i);
            int px = cx + (int) Math.round((s.x() - o.x()) / far * (size / 2 - 6)), py = cy + (int) Math.round((s.z() - o.z()) / far * (size / 2 - 6));
            boolean hot = i == hover;
            int c = s.start() ? RED : s.fav() ? YELLOW : BONE;
            int r = hot ? 4 + (int) (2 * Math.sin(now / 120.0)) : 3;
            g.fill(px - r - 1, py - r - 1, px + r + 2, py + r + 2, alpha(0xFF000000, in));
            g.fill(px - r, py - r, px + r + 1, py + r + 1, alpha(c, in));
            if (!hot) label(g, s.start() ? "INICIO" : "#" + s.num(), px + 6, py - 4, 0.75f, alpha(c, in * 0.8f));
            if (hot) {
                String n = s.start() ? "INICIO" : "#" + s.num();
                label(g, n, px + 7, py - 4, 1f, TEXT);
            }
        }
        label(g, "N", cx - 2, y0 + 4, 1f, alpha(RED, in));
        body(g, Math.round(far) + " m", x0 + 4, y0 + size - 12, alpha(MUTED, in));
    }

    void go(Spot s) {
        chosen = true;
        boolean first = NetClient.i(NetClient.me, "exp", 0) == 0 && spots.size() == 1;
        Loading.start(first ? "GENERANDO MUNDO" : "VIAJANDO AL EXTERIOR", BONE, 2600, s.start() ? "inicio" : "terminal #" + s.num());
        NetClient.send("spawnGo", java.util.Map.of("key", s.key(), "start", s.start()));
        onClose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (hover >= 0) {
            Spot s = spots.get(hover);
            int x = cardX(), y = cardY(hover), w = cardW();
            if (!s.start() && mx >= x + w - 22 && mx < x + w - 4 && my >= y + 6 && my < y + 24 || button == 1 && !s.start()) {
                NetClient.send("pcFav", java.util.Map.of("key", s.key()));
                for (int i = 0; i < spots.size(); i++) { Spot o = spots.get(i); spots.set(i, new Spot(o.key(), o.num(), o.x(), o.z(), !o.start() && o.key() == s.key(), o.start())); }
                click();
                return true;
            }
            click();
            go(s);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.max(0, Math.min(Math.max(0, spots.size() - visible()), scroll - (int) Math.signum(sy)));
        return true;
    }

    @Override
    public void removed() { if (!chosen) NetClient.send("spawnCancel", null); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
