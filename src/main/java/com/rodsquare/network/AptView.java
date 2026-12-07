package com.rodsquare.network;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

import static com.rodsquare.network.Ui.*;

/**
 * CASA → DEPARTAMENTOS: the four towers around the square, turning, seen through (x-ray): every flat for sale is a slab of
 * colour inside its tower (free, sold, yours), the chosen one with its rooms drawn on it. Beside it, the list: price,
 * whose, BUY, GO.
 */
final class AptView {
    private AptView() { }

    static JsonObject data;
    static long askedAt;
    static int sel = -2, scroll;
    static final int VX = 16, VY = 60, VW = 340, VH = 264, LX = 364, LW = 220, ROWS = 7;
    static final int GOLD = 0xFFD4AF37, GOLD_HI = 0xFFF3D98B, GOLD_DIM = 0xFF6E5A22;

    static void ask() { long now = Util.getMillis(); if (now - askedAt > 4000) { askedAt = now; NetClient.send("aptList", java.util.Map.of()); } }
    static List<JsonObject> list() { List<JsonObject> l = new ArrayList<>(); if (data != null) for (var e : NetClient.arr(data, "list")) l.add(e.getAsJsonObject()); return l; }
    static JsonObject chosen() { for (JsonObject o : list()) if (NetClient.i(o, "id", -9) == sel) return o; return null; }

    static void build(MenuScreen s) {
        ask();
        List<JsonObject> l = list();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, l.size() - ROWS)));
        for (int i = 0; i < Math.min(ROWS, l.size() - scroll); i++) {
            JsonObject o = l.get(scroll + i);
            int id = NetClient.i(o, "id", -9);
            s.addBtn(new NButton(LX, VY + 22 + i * 20, LW, 18, ClientEvents.vt(""), b -> { sel = id; s.reb(); }, id == sel)).accent(GOLD);
        }
        JsonObject c = chosen();
        if (c == null) return;
        int id = NetClient.i(c, "id", -9);
        boolean mine = NetClient.b(c, "mine"), free = NetClient.s(c, "owner", "").isEmpty();
        if (mine || Minecraft().player != null && Minecraft().player.hasPermissions(2)) s.addBtn(new NButton(LX, VY + VH - 20, 60, 18, ClientEvents.vt("IR"), b -> NetClient.send("aptGo", java.util.Map.of("id", id)), false)).accent(GOLD);
        if (free && id >= 0) s.addBtn(new NButton(LX + 64, VY + VH - 20, LW - 64, 18, ClientEvents.vt("ADQUIRIR · " + String.format("%,d", NetClient.i(c, "price", 0)).replace(',', '.') + " ◆"), b -> NetClient.send("aptBuy", java.util.Map.of("id", id)), false)).primary(GOLD);
    }
    static net.minecraft.client.Minecraft Minecraft() { return net.minecraft.client.Minecraft.getInstance(); }

    static void draw(MenuScreen s, GuiGraphics g, int mx, int my, float a, long now) {
        ask();
        g.fillGradient(VX, VY, VX + VW, VY + VH, alpha(0xFF14110A, a), alpha(0xFF050505, a));   // night, warm at the top
        g.renderOutline(VX, VY, VW, VH, alpha(GOLD_DIM, a));
        g.renderOutline(VX + 3, VY + 3, VW - 6, VH - 6, alpha(0x60D4AF37, a));
        for (int[] k : new int[][]{{VX, VY, 1, 1}, {VX + VW, VY, -1, 1}, {VX, VY + VH, 1, -1}, {VX + VW, VY + VH, -1, -1}}) {   // gold corners
            g.fill(Math.min(k[0], k[0] + k[2] * 14), Math.min(k[1], k[1] + k[3] * 2), Math.max(k[0], k[0] + k[2] * 14), Math.max(k[1], k[1] + k[3] * 2), alpha(GOLD, a));
            g.fill(Math.min(k[0], k[0] + k[2] * 2), Math.min(k[1], k[1] + k[3] * 14), Math.max(k[0], k[0] + k[2] * 2), Math.max(k[1], k[1] + k[3] * 14), alpha(GOLD, a));
        }
        List<JsonObject> l = list();
        if (data == null) { s.text(g, "Cargando…", VX + 8, VY + 8, MUTED, a); return; }
        // ---- the towers, through
        double yaw = now / 9000.0, pitch = 0.5, sc = VH / 330.0;
        float cx = VX + VW / 2f, cy = VY + VH * 0.8f;
        List<Quad> quads = new ArrayList<>();
        for (var te : NetClient.arr(data, "towers")) {
            var t = te.getAsJsonArray();
            float x0 = t.get(0).getAsInt(), z0 = t.get(1).getAsInt(), x1 = t.get(2).getAsInt() + 1, z1 = t.get(3).getAsInt() + 1, h = t.get(4).getAsInt();
            box(quads, x0, 0, z0, x1, h, z1, yaw, pitch, sc, cx, cy, 0x16D4AF37);
        }
        for (JsonObject o : l) {
            int id = NetClient.i(o, "id", -9);
            boolean mine = NetClient.b(o, "mine"), free = NetClient.s(o, "owner", "").isEmpty(), on = id == sel;
            int col = on ? 0xE0F3D98B : mine ? 0xD0FFFFFF : free ? 0x90D4AF37 : 0x70505050;
            float x0 = NetClient.i(o, "x0", 0), z0 = NetClient.i(o, "z0", 0), x1 = NetClient.i(o, "x1", 0) + 1, z1 = NetClient.i(o, "z1", 0) + 1, y = NetClient.i(o, "y", 0);
            box(quads, x0, y, z0, x1, y + (on ? 8 : 1.5f), z1, yaw, pitch, sc, cx, cy, on ? 0x40F3D98B : col);
            if (on) {   // its rooms, on the floor: living, bedroom, kitchen, table
                float w = x1 - x0, d = z1 - z0;
                flat(quads, x0 + 3, z0 + 3, x0 + 15, z0 + 13, y + 0.2f, yaw, pitch, sc, cx, cy, 0xD0F4F4F2);
                flat(quads, x1 - 16, z0 + 3, x1 - 3, z0 + 13, y + 0.2f, yaw, pitch, sc, cx, cy, 0xD0B08A5A);
                flat(quads, x0 + 4, z1 - 8, x0 + 21, z1 - 2, y + 0.2f, yaw, pitch, sc, cx, cy, 0xD0A0A0A0);
                flat(quads, x0 + w / 2 - 5, z0 + d / 2 + 1, x0 + w / 2 + 5, z0 + d / 2 + 6, y + 0.2f, yaw, pitch, sc, cx, cy, 0xD05A3A22);
                flat(quads, x0, z0, x1, z1, y + 0.1f, yaw, pitch, sc, cx, cy, 0xC0303030);
            }
        }
        quads.sort((p, q) -> Float.compare(q.d(), p.d()));
        Matrix4f m = g.pose().last().pose();
        var vc = g.bufferSource().getBuffer(RenderType.gui());
        g.enableScissor(VX + 1, VY + 1, VX + VW - 1, VY + VH - 1);
        RenderSystem.enableBlend();
        for (Quad q : quads) {
            int c = alpha(q.c(), a);
            for (int i = 0; i < 4; i++) vc.addVertex(m, q.p()[i * 2], q.p()[i * 2 + 1], 0).setColor(c);
        }
        g.flush();
        g.disableScissor();
        s.text(g, "C O L E C C I Ó N   P R I V A D A", VX + 12, VY + 10, GOLD, a);
        s.title(g, "DEPARTAMENTOS", VX + 12, VY + 22, 1.6f, GOLD_HI, a);
        float sh = (now % 3200) / 3200f;   // a glint running along the gold line
        g.fill(VX + 12, VY + 44, VX + 150, VY + 45, alpha(GOLD_DIM, a));
        int gx = VX + 12 + (int) (sh * 160) - 20;
        g.fill(Math.max(VX + 12, gx), VY + 44, Math.min(VX + 150, gx + 20), VY + 45, alpha(GOLD_HI, a));
        s.text(g, "PISOS ENTEROS · VISTA A TODA LA CIUDAD", VX + 12, VY + 50, 0xFF9C8B5E, a);
        s.text(g, "■ disponible   ■ vendido   ■ tuyo", VX + 12, VY + VH - 16, MUTED, a);
        int lw = Minecraft().font.width("■ disponible   ");
        s.text(g, "■", VX + 12, VY + VH - 16, GOLD, a); s.text(g, "■", VX + 12 + lw, VY + VH - 16, 0xFF606060, a); s.text(g, "■", VX + 12 + Minecraft().font.width("■ disponible   ■ vendido   "), VY + VH - 16, 0xFFFFFFFF, a);
        // ---- the list
        s.text(g, "R E S I D E N C I A S", LX, VY + 6, GOLD, a);
        if (l.size() > ROWS) s.text(g, (scroll + 1) + "–" + Math.min(l.size(), scroll + ROWS) + " de " + l.size() + " · rueda", LX + LW - 90, VY + 6, MUTED, a);
        for (int i = 0; i < Math.min(ROWS, l.size() - scroll); i++) {
            JsonObject o = l.get(scroll + i);
            int id = NetClient.i(o, "id", -9), y = VY + 22 + i * 20;
            String owner = NetClient.s(o, "owner", "");
            String name = id == -1 ? "ÁTICO · TORRE B" : "TORRE " + "ABCD".charAt(NetClient.i(o, "t", 0)) + " · PISO " + NetClient.i(o, "k", 0);
            s.text(g, name, LX + 5, y + 5, TEXT, a);
            String st = NetClient.b(o, "mine") ? "TUYO" : !owner.isEmpty() ? "VENDIDO" : String.format("%,d", NetClient.i(o, "price", 0)).replace(',', '.') + " ◆";
            s.text(g, st, LX + LW - 5 - Minecraft().font.width(st), y + 5, NetClient.b(o, "mine") ? 0xFFFFFFFF : owner.isEmpty() ? GOLD_HI : 0xFF606060, a);
        }
        JsonObject c = chosen();
        int iy = VY + 26 + ROWS * 20;
        g.fill(LX, iy - 4, LX + LW, iy - 3, alpha(GOLD_DIM, a));
        if (c == null) { s.text(g, "Elegí una residencia.", LX, iy + 4, MUTED, a); return; }
        boolean free = NetClient.s(c, "owner", "").isEmpty();
        int id = NetClient.i(c, "id", -9);
        s.title(g, id == -1 ? "ÁTICO · TORRE B" : "TORRE " + "ABCD".charAt(NetClient.i(c, "t", 0)) + " · PISO " + NetClient.i(c, "k", 0), LX, iy + 2, 1.1f, GOLD_HI, a);
        int w = NetClient.i(c, "x1", 0) - NetClient.i(c, "x0", 0) + 1, d = NetClient.i(c, "z1", 0) - NetClient.i(c, "z0", 0) + 1;
        s.text(g, w + " × " + d + " · " + (w * d) + " m² · piso entero", LX, iy + 18, SOFT, a);
        s.text(g, id == -1 ? "No se vende." : free ? "Living, cocina, comedor, dormitorio." : "Residente: " + NetClient.s(c, "owner", ""), LX, iy + 30, id == -1 || free ? SOFT : GOLD, a);
        if (free && id >= 0) s.text(g, "Diamantes de tu inventario, no de El Pozo.", LX, iy + 42, MUTED, a);
    }

    static float[] pt(float x, float y, float z, double yaw, double pitch, double sc, float cx, float cy) {
        double xr = x * Math.cos(yaw) - z * Math.sin(yaw), zr = x * Math.sin(yaw) + z * Math.cos(yaw);
        double up = y * Math.cos(pitch) + zr * Math.sin(pitch), depth = zr * Math.cos(pitch) - y * Math.sin(pitch);
        return new float[]{(float) (cx + xr * sc), (float) (cy - up * sc), (float) depth};
    }

    record Quad(float[] p, float d, int c) { }

    static void quad(List<Quad> out, float[][] p, int col) {
        float d = 0;
        for (float[] q : p) d += q[2];
        out.add(new Quad(new float[]{p[0][0], p[0][1], p[1][0], p[1][1], p[2][0], p[2][1], p[3][0], p[3][1]}, d / 4, col));
    }

    static void flat(List<Quad> out, float x0, float z0, float x1, float z1, float y, double yaw, double pitch, double sc, float cx, float cy, int col) {
        quad(out, new float[][]{pt(x0, y, z0, yaw, pitch, sc, cx, cy), pt(x1, y, z0, yaw, pitch, sc, cx, cy), pt(x1, y, z1, yaw, pitch, sc, cx, cy), pt(x0, y, z1, yaw, pitch, sc, cx, cy)}, col);
    }

    static void box(List<Quad> out, float x0, float y0, float z0, float x1, float y1, float z1, double yaw, double pitch, double sc, float cx, float cy, int col) {
        float[][] c = new float[8][];
        for (int i = 0; i < 8; i++) c[i] = pt((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1, yaw, pitch, sc, cx, cy);
        int[][] faces = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
        for (int[] f : faces) quad(out, new float[][]{c[f[0]], c[f[1]], c[f[2]], c[f[3]]}, col);
    }
}
