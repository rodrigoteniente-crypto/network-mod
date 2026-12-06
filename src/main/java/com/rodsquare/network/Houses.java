package com.rodsquare.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;

import static com.rodsquare.network.Ui.*;

/**
 * The house you get at each level, drawn as little pixel buildings: what you have in colour, the next one waiting,
 * the rest as black silhouettes with a padlock. And the size chart: your square next to everybody else's.
 */
final class Houses {
    static final String[] NAMES = {"TERRENO", "CASILLA", "CASA", "DOS PISOS", "CASA CON PATIO", "CASA + ANEXO", "TORRE", "MANSIÓN", "RASCACIELOS"};
    /** Parts on a 16x16 grid: {x, y, w, h, kind}: 0 wall, 1 roof, 2 window, 3 door, 4 detail. Ground is y = 16. */
    static final int[][][] SHAPES = {
        {{5, 12, 6, 4, 0}, {4, 11, 8, 1, 1}, {5, 10, 6, 1, 1}, {6, 9, 4, 1, 1}, {7, 13, 2, 3, 3}, {2, 15, 1, 1, 4}, {13, 15, 1, 1, 4}},
        {{4, 10, 8, 6, 0}, {3, 9, 10, 1, 1}, {4, 8, 8, 1, 1}, {5, 7, 6, 1, 1}, {6, 6, 4, 1, 1}, {7, 12, 2, 4, 3}, {5, 11, 2, 2, 2}},
        {{3, 9, 10, 7, 0}, {2, 8, 12, 1, 1}, {3, 7, 10, 1, 1}, {4, 6, 8, 1, 1}, {5, 5, 6, 1, 1}, {10, 3, 2, 4, 4}, {7, 12, 2, 4, 3}, {4, 10, 2, 2, 2}, {10, 10, 2, 2, 2}},
        {{3, 6, 10, 10, 0}, {2, 5, 12, 1, 1}, {3, 4, 10, 1, 1}, {4, 3, 8, 1, 1}, {4, 7, 2, 2, 2}, {10, 7, 2, 2, 2}, {4, 11, 2, 2, 2}, {10, 11, 2, 2, 2}, {7, 12, 2, 4, 3}},
        {{2, 7, 12, 9, 0}, {1, 6, 14, 1, 1}, {2, 5, 12, 1, 1}, {4, 4, 8, 1, 1}, {3, 8, 2, 2, 2}, {6, 8, 2, 2, 2}, {9, 8, 2, 2, 2}, {12, 8, 1, 2, 2}, {3, 12, 2, 2, 2}, {11, 12, 2, 2, 2}, {7, 12, 2, 4, 3}, {0, 14, 1, 2, 4}, {15, 14, 1, 2, 4}},
        {{1, 6, 9, 10, 0}, {10, 10, 5, 6, 0}, {0, 5, 11, 1, 1}, {1, 4, 9, 1, 1}, {3, 3, 5, 1, 1}, {10, 9, 6, 1, 1}, {2, 7, 2, 2, 2}, {6, 7, 2, 2, 2}, {2, 11, 2, 2, 2}, {11, 11, 3, 2, 2}, {5, 12, 2, 4, 3}},
        {{4, 3, 8, 13, 0}, {3, 2, 10, 1, 1}, {5, 1, 6, 1, 1}, {5, 4, 2, 2, 2}, {9, 4, 2, 2, 2}, {5, 8, 2, 2, 2}, {9, 8, 2, 2, 2}, {5, 11, 2, 2, 2}, {9, 11, 2, 2, 2}, {7, 13, 2, 3, 3}, {7, 0, 2, 1, 4}},
        {{0, 8, 16, 8, 0}, {6, 3, 4, 13, 0}, {0, 7, 16, 1, 1}, {5, 2, 6, 1, 1}, {6, 1, 4, 1, 1}, {1, 9, 2, 2, 2}, {4, 9, 1, 2, 2}, {11, 9, 1, 2, 2}, {13, 9, 2, 2, 2}, {7, 4, 2, 2, 2}, {7, 7, 2, 2, 2}, {1, 12, 2, 2, 2}, {13, 12, 2, 2, 2}, {7, 12, 2, 4, 3}},
        {{4, 2, 8, 14, 0}, {3, 1, 10, 1, 1}, {7, -2, 1, 3, 4}, {5, 3, 1, 1, 2}, {7, 3, 1, 1, 2}, {9, 3, 1, 1, 2}, {5, 5, 1, 1, 2}, {8, 5, 1, 1, 2}, {10, 5, 1, 1, 2}, {6, 7, 1, 1, 2}, {9, 7, 1, 1, 2}, {5, 9, 1, 1, 2}, {7, 9, 1, 1, 2}, {10, 9, 1, 1, 2}, {6, 11, 1, 1, 2}, {9, 11, 1, 1, 2}, {7, 13, 2, 3, 3}}};
    static final int[] COLORS = {BONE, RED, YELLOW, INK, SOFT};

    /** mode 0: yours (colour), 1: the next one (dark, outlined in yellow), 2: locked (black silhouette + padlock). */
    static void draw(GuiGraphics g, float x, float y, float size, int level, int mode, float a, long now) {
        int[][] shape = SHAPES[Math.max(0, Math.min(SHAPES.length - 1, level))];
        float u = size / 16f;
        int edge = mode == 1 ? alpha(YELLOW, a * (0.55f + 0.45f * (float) Math.sin(now / 240.0))) : alpha(mode == 2 ? 0xFF3A3A3A : 0xFF000000, a);
        for (int[] p : shape) rect(g, x + (p[0] - 0.6f) * u, y + (p[1] - 0.6f) * u, (p[2] + 1.2f) * u, (p[3] + 1.2f) * u, edge);   // outline pass
        for (int[] p : shape) {
            int c = mode == 0 ? COLORS[p[4]] : mode == 1 ? (p[4] == 2 ? 0xFF2A2A22 : 0xFF151515) : 0xFF000000;
            if (mode == 0 && p[4] == 2 && (now / 900 + p[0] + p[1]) % 7 == 0) c = 0xFFFFE9A0;   // a window flickers
            rect(g, x + p[0] * u, y + p[1] * u, p[2] * u, p[3] * u, alpha(c, a));
        }
        if (mode == 2) padlock(g, Math.round(x + size / 2), Math.round(y + size * 0.62f), Math.max(1, Math.round(size / 16f)), alpha(MUTED, a));
    }

    static void rect(GuiGraphics g, float x, float y, float w, float h, int c) { g.fill(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h), c); }

    /** A padlock about 6 units wide, centred on (cx, cy). */
    static void padlock(GuiGraphics g, int cx, int cy, int u, int c) {
        g.fill(cx - 2 * u, cy - 5 * u, cx - u, cy - u, c);
        g.fill(cx + u, cy - 5 * u, cx + 2 * u, cy - u, c);
        g.fill(cx - 2 * u, cy - 6 * u, cx + 2 * u, cy - 5 * u, c);
        g.fill(cx - 3 * u, cy - u, cx + 3 * u, cy + 4 * u, c);
        g.fill(cx - Math.max(1, u / 2), cy, cx + Math.max(1, u / 2) + (u > 1 ? 0 : 1), cy + 2 * u, 0xFF000000);
    }

    /** The three sizes of a lot, to scale, with what each costs; `level` is the size of the lot you are on (0: none). */
    static void sizes(GuiGraphics g, int x, int y, int w, int level, float a, long now) {
        int cell = w / 3;
        for (int i = 1; i <= Plots.LOT_MAX; i++) {
            int side = Plots.areaOf(i), px = Math.round(side * 1.75f), cx = x + (i - 1) * cell, bx = cx + 2, by = y + 30 - px;
            boolean has = level >= i, next = level + 1 == i;
            int c = has ? YELLOW : next ? alpha(YELLOW, 0.55f + 0.45f * (float) Math.sin(now / 240.0)) : 0xFF4A4A4A;
            if (has) g.fill(bx, by, bx + px, by + px, alpha(0x55FFD23F, a));
            g.renderOutline(bx, by, px, px, alpha(c, a));
            label(g, side + "×" + side, cx + 36, y + 6, 1.2f, alpha(has ? YELLOW : next ? TEXT : MUTED, a));
            label(g, i == 1 ? "EL LOTE: " + Plots.LOT_PRICE : "+" + Plots.upCost(i - 1) + " GUARDADOS", cx + 36, y + 20, 0.75f, alpha(has ? SOFT : MUTED, a));
        }
    }

    /** Which little house stands for this much ground (blocks). */
    static int stage(int size) {
        int[] from = {0, 144, 256, 512, 768, 1024, 1536, 2048, 3072};
        int s = 0;
        for (int i = 0; i < from.length; i++) if (size >= from[i]) s = i;
        return s;
    }

    /** A house's ground as the side of one square: what the chart draws to scale. */
    static float side(int size) { return (float) Math.sqrt(Math.max(1, size)); }

    /**
     * You against the city: every house as a square to scale, biggest first, yours in yellow. When yours is the big
     * one, everybody else's looks tiny next to it, which is the point.
     */
    static void chart(GuiGraphics g, int x, int y, int w, int h, int mySize, boolean owned, List<Integer> sizes, float a, float grow) {
        List<float[]> sq = new ArrayList<>();   // side, mine
        boolean placed = false;
        float mine = owned ? side(mySize) : 0;
        for (int v : sizes) {
            float s = side(v);
            if (owned && !placed && Math.abs(s - mine) < 0.01f) { sq.add(new float[]{s, 1}); placed = true; }
            else sq.add(new float[]{s, 0});
        }
        if (owned && !placed) sq.add(new float[]{mine, 1});
        if (!owned) sq.add(new float[]{8, 2});   // what you'd start with
        sq.sort((p, q) -> Float.compare(q[0], p[0]));
        float max = sq.isEmpty() ? 16 : Math.max(16, sq.get(0)[0]);
        int gap = 3;
        float scale = (h - 12) / max;
        // fit as many as the width allows, always keeping yours
        float used = 0;
        List<float[]> shown = new ArrayList<>();
        for (float[] s : sq) { float sw = s[0] * scale; if (used + sw + gap > w && s[1] == 0) continue; shown.add(s); used += sw + gap; }
        float cx = x, base = y + h - 10;
        for (float[] s : shown) {
            float side = s[0] * scale * grow;
            int col = s[1] == 1 ? YELLOW : s[1] == 2 ? 0xFF4A4A4A : 0xFF6A6A66;
            if (s[1] == 1) { rect(g, cx, base - side, side, side, alpha(0x55FFD23F, a)); g.renderOutline(Math.round(cx), Math.round(base - side), Math.max(1, Math.round(side)), Math.max(1, Math.round(side)), alpha(col, a)); label(g, "VOS", Math.round(cx), Math.round(base - side) - 9, 0.75f, alpha(YELLOW, a)); }
            else if (s[1] == 2) { g.renderOutline(Math.round(cx), Math.round(base - side), Math.max(1, Math.round(side)), Math.max(1, Math.round(side)), alpha(col, a)); label(g, "VOS?", Math.round(cx), Math.round(base - side) - 9, 0.75f, alpha(MUTED, a)); }
            else rect(g, cx, base - side, side, side, alpha(col, a * 0.8f));
            cx += s[0] * scale + gap;
        }
        g.fill(x, Math.round(base), x + w, Math.round(base) + 1, alpha(LINE, a));
        String foot = sizes.isEmpty() ? "TODAVÍA NO HAY CASAS: SÉ EL PRIMERO" : sizes.size() + (sizes.size() == 1 ? " CASA EN LA CIUDAD" : " CASAS EN LA CIUDAD") + (owned ? "  ·  LA TUYA EN AMARILLO" : "");
        label(g, foot, x, Math.round(base) + 2, 0.75f, alpha(MUTED, a));
    }
}
