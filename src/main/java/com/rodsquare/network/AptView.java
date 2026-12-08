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

    /** The finish chosen before buying: floor and walls. */
    static int fl, wl;

    /** A flat's chip: its floor, coloured by whether it is for sale, sold or yours. */
    static int[] chip(JsonObject o) {
        int id = NetClient.i(o, "id", -9), t = id == -1 ? 1 : NetClient.i(o, "t", 0), row = 0;
        for (JsonObject p : list()) { if (p == o) break; int pt = NetClient.i(p, "id", -9) == -1 ? 1 : NetClient.i(p, "t", 0); if (pt == t) row++; }
        int cw = (LW - 6) / 4;
        return new int[]{LX + t * (cw + 2), VY + 30 + row * 20, cw, 18};
    }

    static void build(MenuScreen s) {
        ask();
        for (JsonObject o : list()) {   // the four towers side by side, their floors one under the other (the top one first in B)
            int id = NetClient.i(o, "id", -9);
            int[] r = chip(o);
            String owner = NetClient.s(o, "owner", "");
            String nm = id == -1 ? "ÁTICO" : "PISO " + NetClient.i(o, "k", 0);
            s.addBtn(new NButton(r[0], r[1], r[2], r[3], ClientEvents.vt(nm), b -> { sel = id; s.reb(); }, id == sel)).accent(NetClient.b(o, "mine") ? 0xFFFFFFFF : owner.isEmpty() ? GOLD : 0xFF606060);
        }
        JsonObject c = chosen();
        if (c == null) return;
        int id = NetClient.i(c, "id", -9);
        boolean mine = NetClient.b(c, "mine"), free = NetClient.s(c, "owner", "").isEmpty();
        if (mine || NetClient.b(c, "boss")) s.addBtn(new NButton(LX, VY + VH - 20, free && id >= 0 ? 60 : LW, 18, ClientEvents.vt("IR"), b -> NetClient.send("aptGo", java.util.Map.of("id", id)), false)).accent(GOLD);
        if (free && id >= 0) {
            var fb = NetClient.arr(data, "floorB"); var wb = NetClient.arr(data, "wallB");
            for (int k = 0; k < fb.size(); k++) { int v = k; s.addBtn(new Swatch(LX + k * 22, VY + 168, block(fb.get(k).getAsString()), k == fl, NetClient.arr(data, "floors").get(k).getAsString(), () -> { fl = v; s.reb(); })); }
            for (int k = 0; k < wb.size(); k++) { int v = k; s.addBtn(new Swatch(LX + k * 22, VY + 204, block(wb.get(k).getAsString()), k == wl, NetClient.arr(data, "walls").get(k).getAsString(), () -> { wl = v; s.reb(); })); }
            s.addBtn(new NButton(LX + (mine || NetClient.b(c, "boss") ? 64 : 0), VY + VH - 20, LW - (mine || NetClient.b(c, "boss") ? 64 : 0), 18, ClientEvents.vt("ADQUIRIR · " + String.format("%,d", NetClient.i(c, "price", 0)).replace(',', '.') + " ◆"), b -> NetClient.send("aptBuy", java.util.Map.of("id", id, "fl", fl, "wl", wl)), false)).primary(GOLD);
        }
    }
    static net.minecraft.world.item.ItemStack block(String id) { return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(id))); }
    static net.minecraft.world.level.block.state.BlockState state(String id) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(id)).defaultBlockState(); }

    /** A finish to pick: the block itself, gold around the chosen one. */
    static final class Swatch extends net.minecraft.client.gui.components.Button {
        final net.minecraft.world.item.ItemStack it; final boolean on;
        Swatch(int x, int y, net.minecraft.world.item.ItemStack it, boolean on, String name, Runnable r) { super(x, y, 20, 20, net.minecraft.network.chat.Component.literal(name), b -> r.run(), DEFAULT_NARRATION); this.it = it; this.on = on; setTooltip(net.minecraft.client.gui.components.Tooltip.create(ClientEvents.vt(name))); }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            g.fill(getX(), getY(), getX() + 20, getY() + 20, 0xFF0C0A06);
            g.renderOutline(getX(), getY(), 20, 20, on ? GOLD_HI : isHovered() ? GOLD : 0xFF3A3220);
            if (on) g.renderOutline(getX() - 1, getY() - 1, 22, 22, GOLD);
            g.renderItem(it, getX() + 2, getY() + 2);
        }
    }

    /** What the flat will look like inside: a corner of it, in the floor and walls chosen, turning slowly. */
    static void room(GuiGraphics g, int cx, int cy, float size, long now) {
        if (data == null) return;
        var fb = NetClient.arr(data, "floorB"); var wb = NetClient.arr(data, "wallB");
        if (fb.isEmpty() || wb.isEmpty()) return;
        var floor = state(fb.get(Math.floorMod(fl, fb.size())).getAsString()); var wall = state(wb.get(Math.floorMod(wl, wb.size())).getAsString());
        var glass = state("glass"); var ceilLamp = state("pearlescent_froglight");
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 250);
        float s = size / 9f;
        pose.scale(s, -s, s);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(26));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(45 + (float) Math.sin(now / 2600.0) * 25));
        pose.translate(-3, -2, -3);
        var br = Minecraft().getBlockRenderer();
        for (int x = 0; x < 6; x++) for (int z = 0; z < 6; z++) put(br, pose, g, floor, x, 0, z);
        for (int i = 0; i < 6; i++) for (int h = 1; h <= 4; h++) {   // two walls: columns in the colour, glass between
            put(br, pose, g, i % 3 == 0 ? wall : glass, i, h, 0);
            if (i > 0) put(br, pose, g, i % 3 == 0 ? wall : glass, 0, h, i);
        }
        put(br, pose, g, ceilLamp, 3, 5, 3);
        g.flush();
        pose.popPose();
    }
    static void put(net.minecraft.client.renderer.block.BlockRenderDispatcher br, com.mojang.blaze3d.vertex.PoseStack pose, GuiGraphics g, net.minecraft.world.level.block.state.BlockState st, int x, int y, int z) {
        pose.pushPose(); pose.translate(x, y, z);
        br.renderSingleBlock(st, pose, g.bufferSource(), 0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        pose.popPose();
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
        double yaw = now / 9000.0, pitch = 0.5, sc = VH / 255.0;
        float cx = VX + VW / 2f, cy = VY + VH * 0.9f;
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
            if (on) flat(quads, x0, z0, x1, z1, y + 0.1f, yaw, pitch, sc, cx, cy, 0xC0303030);   // its floor, empty: yours to make
        }
        quads.sort((p, q) -> Float.compare(q.d(), p.d()));
        Matrix4f m = g.pose().last().pose();
        var vc = g.bufferSource().getBuffer(RenderType.gui());
        RenderSystem.enableBlend();
        for (Quad q : quads) {
            int c = alpha(q.c(), a);
            for (int i = 0; i < 4; i++) vc.addVertex(m, q.p()[i * 2], q.p()[i * 2 + 1], 0).setColor(c);
        }
        g.flush();
        s.text(g, "C O L E C C I Ó N   P R I V A D A", VX + 12, VY + 10, GOLD, a);
        s.title(g, "DEPARTAMENTOS", VX + 12, VY + 22, 1.6f, GOLD_HI, a);
        float sh = (now % 3200) / 3200f;   // a glint running along the gold line
        g.fill(VX + 12, VY + 44, VX + 150, VY + 45, alpha(GOLD_DIM, a));
        int gx = VX + 12 + (int) (sh * 160) - 20;
        g.fill(Math.max(VX + 12, gx), VY + 44, Math.min(VX + 150, gx + 20), VY + 45, alpha(GOLD_HI, a));
        s.text(g, "PISOS ENTEROS · VISTA A TODA LA CIUDAD", VX + 12, VY + 50, 0xFF9C8B5E, a);
        int lx = VX + 12, ly = VY + VH - 16;
        for (Object[] k : new Object[][]{{GOLD, "disponible"}, {0xFF606060, "vendido"}, {0xFFFFFFFF, "tuyo"}}) {
            g.fill(lx, ly + 1, lx + 6, ly + 7, alpha((Integer) k[0], a));
            s.text(g, (String) k[1], lx + 10, ly, MUTED, a);
            lx += 18 + Minecraft().font.width((String) k[1]);
        }
        // ---- the towers, side by side, and the chosen one
        s.text(g, "R E S I D E N C I A S", LX, VY + 6, GOLD, a);
        int cw = (LW - 6) / 4;
        for (int t = 0; t < 4; t++) s.text(g, "TORRE " + "ABCD".charAt(t), LX + t * (cw + 2) + 2, VY + 18, 0xFF9C8B5E, a);
        JsonObject c = chosen();
        int iy = VY + 112;
        g.fill(LX, iy - 4, LX + LW, iy - 3, alpha(GOLD_DIM, a));
        if (c == null) { s.text(g, "Elegí una residencia.", LX, iy + 4, MUTED, a); return; }
        boolean free = NetClient.s(c, "owner", "").isEmpty();
        int id = NetClient.i(c, "id", -9);
        s.title(g, id == -1 ? "ÁTICO · TORRE B" : "TORRE " + "ABCD".charAt(NetClient.i(c, "t", 0)) + " · PISO " + NetClient.i(c, "k", 0), LX, iy + 2, 1.1f, GOLD_HI, a);
        int w = NetClient.i(c, "x1", 0) - NetClient.i(c, "x0", 0) + 1, d = NetClient.i(c, "z1", 0) - NetClient.i(c, "z0", 0) + 1;
        s.text(g, w + " × " + d + " · " + (w * d) + " m² · piso entero, vacío", LX, iy + 18, SOFT, a);
        if (id == -1 || !free) { s.text(g, id == -1 ? "No se vende." : "Residente: " + NetClient.s(c, "owner", ""), LX, iy + 32, GOLD, a); return; }
        s.text(g, "PISO · " + NetClient.arr(data, "floors").get(Math.floorMod(fl, Math.max(1, NetClient.arr(data, "floors").size()))).getAsString(), LX, VY + 158, 0xFF9C8B5E, a);
        s.text(g, "PAREDES · " + NetClient.arr(data, "walls").get(Math.floorMod(wl, Math.max(1, NetClient.arr(data, "walls").size()))).getAsString(), LX, VY + 194, 0xFF9C8B5E, a);
        room(g, LX + 186, VY + 212, 46, now);   // a corner of it, as it will be
        s.text(g, "Se paga con diamantes guardados: encima o en tus cofres.", LX, VY + 232, MUTED, a);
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
