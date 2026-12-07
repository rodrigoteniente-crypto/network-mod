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
    static final int VX = 16, VY = 60, VW = 340, VH = 264, LX = 364, LW = 220, ROWS = 9;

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
            s.addBtn(new NButton(LX, VY + 4 + i * 20, LW, 18, ClientEvents.vt(""), b -> { sel = id; s.reb(); }, id == sel)).accent(YELLOW);
        }
        JsonObject c = chosen();
        if (c == null) return;
        int id = NetClient.i(c, "id", -9);
        boolean mine = NetClient.b(c, "mine"), free = NetClient.s(c, "owner", "").isEmpty();
        if (mine || Minecraft().player != null && Minecraft().player.hasPermissions(2)) s.btn("IR", LX, VY + VH - 20, 60, b -> NetClient.send("aptGo", java.util.Map.of("id", id)));
        if (free && id >= 0) s.primary("COMPRAR · " + NetClient.i(c, "price", 0) + " ◆", LX + 64, VY + VH - 20, LW - 64, b -> NetClient.send("aptBuy", java.util.Map.of("id", id)));
    }
    static net.minecraft.client.Minecraft Minecraft() { return net.minecraft.client.Minecraft.getInstance(); }

    static void draw(MenuScreen s, GuiGraphics g, int mx, int my, float a, long now) {
        ask();
        g.fill(VX, VY, VX + VW, VY + VH, alpha(0xFF0A0A0A, a));
        g.renderOutline(VX, VY, VW, VH, alpha(LINE, a));
        List<JsonObject> l = list();
        if (data == null) { s.text(g, "Cargando…", VX + 8, VY + 8, MUTED, a); return; }
        // ---- the towers, through
        double yaw = now / 9000.0, pitch = 0.5, sc = VH / 330.0;
        float cx = VX + VW / 2f, cy = VY + VH * 0.8f;
        List<Quad> quads = new ArrayList<>();
        for (var te : NetClient.arr(data, "towers")) {
            var t = te.getAsJsonArray();
            float x0 = t.get(0).getAsInt(), z0 = t.get(1).getAsInt(), x1 = t.get(2).getAsInt() + 1, z1 = t.get(3).getAsInt() + 1, h = t.get(4).getAsInt();
            box(quads, x0, 0, z0, x1, h, z1, yaw, pitch, sc, cx, cy, 0x18FFFFFF);
        }
        for (JsonObject o : l) {
            int id = NetClient.i(o, "id", -9);
            boolean mine = NetClient.b(o, "mine"), free = NetClient.s(o, "owner", "").isEmpty(), on = id == sel;
            int col = on ? 0xE0FFD23F : mine ? 0xC000E5FF : id == -1 ? 0x90FF1F3D : free ? 0x9033DD77 : 0x90FF1F3D;
            float x0 = NetClient.i(o, "x0", 0), z0 = NetClient.i(o, "z0", 0), x1 = NetClient.i(o, "x1", 0) + 1, z1 = NetClient.i(o, "z1", 0) + 1, y = NetClient.i(o, "y", 0);
            box(quads, x0, y, z0, x1, y + (on ? 8 : 1.5f), z1, yaw, pitch, sc, cx, cy, on ? 0x40FFD23F : col);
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
        s.title(g, "DEPARTAMENTOS", VX + 8, VY + 8, 1.2f, TEXT, a);
        s.text(g, "■ libre   ■ vendido   ■ tuyo", VX + 8, VY + VH - 14, MUTED, a);
        int lw = Minecraft().font.width("■ libre   ");
        s.text(g, "■", VX + 8, VY + VH - 14, 0xFF33DD77, a); s.text(g, "■", VX + 8 + lw, VY + VH - 14, 0xFFFF1F3D, a); s.text(g, "■", VX + 8 + Minecraft().font.width("■ libre   ■ vendido   "), VY + VH - 14, 0xFF00E5FF, a);
        // ---- the list
        for (int i = 0; i < Math.min(ROWS, l.size() - scroll); i++) {
            JsonObject o = l.get(scroll + i);
            int id = NetClient.i(o, "id", -9), y = VY + 4 + i * 20;
            String owner = NetClient.s(o, "owner", "");
            String name = id == -1 ? "ÁTICO · TORRE B" : "TORRE " + "ABCD".charAt(NetClient.i(o, "t", 0)) + " · PISO " + NetClient.i(o, "k", 0);
            s.text(g, name, LX + 5, y + 5, TEXT, a);
            String st = NetClient.b(o, "mine") ? "TUYO" : !owner.isEmpty() ? owner : NetClient.i(o, "price", 0) + " ◆";
            s.text(g, st, LX + LW - 5 - Minecraft().font.width(st), y + 5, NetClient.b(o, "mine") ? 0xFF00E5FF : owner.isEmpty() ? YELLOW : MUTED, a);
        }
        JsonObject c = chosen();
        int iy = VY + 8 + ROWS * 20;
        if (c == null) { s.text(g, "Elegí uno de la lista.", LX, iy, MUTED, a); return; }
        boolean free = NetClient.s(c, "owner", "").isEmpty();
        int id = NetClient.i(c, "id", -9);
        s.text(g, id == -1 ? "El piso entero de arriba. No se vende." : "El piso entero: living, cocina, dormitorio,", LX, iy, SOFT, a);
        if (id != -1) s.text(g, free ? "comedor y vista de toda la ciudad." : "Dueño: " + NetClient.s(c, "owner", ""), LX, iy + 12, SOFT, a);
        if (free && id >= 0) s.text(g, "Se paga con diamantes de tu inventario.", LX, iy + 26, MUTED, a);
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
