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

    /** 0.72: the tab drawn again. Left: the eight towers in 3D, turning, every flat a slab in its colour (as it always was). Middle: the towers to choose and the chosen one's floors, the highest first. Right: the chosen flat. */
    static int tower;
    static final int PX = VX + 12, PY = VY + 52, PS = 196, FX = VX + 220, FW = 108;
    static final String[] OUT = {"NO", "NE", "SO", "SE"};
    static String tname(int t) { return "TORRE " + (t < 4 ? "" + "ABCD".charAt(t) : OUT[t - 4]); }
    static int towerOf(JsonObject o) { return NetClient.i(o, "id", -9) == -1 ? 1 : NetClient.i(o, "t", 0); }
    /** On the plan: from blocks round the lift to the screen. */
    static int pm(float d) { return Math.round(PS / 2f + d * PS / 300f); }
    static List<JsonObject> floors(int t) {
        List<JsonObject> l = new ArrayList<>();
        for (JsonObject o : list()) if (towerOf(o) == t) l.add(o);
        l.sort((p, q) -> NetClient.i(q, "y", 0) - NetClient.i(p, "y", 0));
        return l;
    }
    static int state(JsonObject o) { return NetClient.b(o, "mine") ? 2 : NetClient.s(o, "owner", "").isEmpty() && NetClient.i(o, "id", -9) >= 0 ? 0 : 1; }   // 0 free, 1 taken, 2 yours
    static int col(int st) { return st == 0 ? RED : st == 1 ? 0xFF606060 : 0xFFFFFFFF; }

    static void build(MenuScreen s) {
        ask();
        if (data == null) return;
        int n = NetClient.arr(data, "towers").size(), bw = (FW - 6) / 4;
        for (int t = 0; t < n; t++) {   // the towers: the four round the square, then the four outer ones
            int tt = t, best = 1; for (JsonObject o : floors(t)) { int st = state(o); if (st == 2) { best = 2; break; } if (st == 0) best = 0; }
            s.addBtn(new NButton(FX + t % 4 * (bw + 2), VY + 52 + t / 4 * 17, bw, 15, ClientEvents.vt(t < 4 ? "" + "ABCD".charAt(t) : OUT[t - 4]), b -> { tower = tt; sel = -2; s.reb(); }, t == tower)).accent(col(best));
        }
        int row = 0;
        for (JsonObject o : floors(tower)) {   // its floors
            int id = NetClient.i(o, "id", -9);
            String nm = id == -1 ? "ÁTICO" : "PISO " + NetClient.i(o, "k", 0) + (state(o) == 0 ? " · " + NetClient.i(o, "price", 0) : "");
            s.addBtn(new NButton(FX, VY + 106 + row++ * 21, FW, 18, ClientEvents.vt(nm), b -> { sel = id; s.reb(); }, id == sel)).accent(col(state(o)));
        }
        JsonObject c = chosen();
        if (c == null) return;
        int id = NetClient.i(c, "id", -9);
        boolean mine = NetClient.b(c, "mine"), free = NetClient.s(c, "owner", "").isEmpty(), go = mine || NetClient.b(c, "boss");
        if (go) s.addBtn(new NButton(LX, VY + VH - 20, free && id >= 0 ? 60 : LW, 18, ClientEvents.vt("IR"), b -> NetClient.send("aptGo", java.util.Map.of("id", id)), false)).accent(RED);
        if (free && id >= 0) {
            var fb = NetClient.arr(data, "floorB"); var wb = NetClient.arr(data, "wallB");
            for (int k = 0; k < fb.size(); k++) { int v = k; s.addBtn(new Swatch(LX + k * 22, VY + 112, block(fb.get(k).getAsString()), k == fl, NetClient.arr(data, "floors").get(k).getAsString(), () -> { fl = v; s.reb(); })); }
            for (int k = 0; k < wb.size(); k++) { int v = k; s.addBtn(new Swatch(LX + k * 22, VY + 150, block(wb.get(k).getAsString()), k == wl, NetClient.arr(data, "walls").get(k).getAsString(), () -> { wl = v; s.reb(); })); }
            s.addBtn(new NButton(LX + (go ? 64 : 0), VY + VH - 20, LW - (go ? 64 : 0), 18, ClientEvents.vt("COMPRAR · " + String.format("%,d", NetClient.i(c, "price", 0)).replace(',', '.') + " ◆"), b -> NetClient.send("aptBuy", java.util.Map.of("id", id, "fl", fl, "wl", wl)), true)).accent(RED);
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
            g.renderOutline(getX(), getY(), 20, 20, on ? TEXT : isHovered() ? RED : 0xFF2E2E2E);
            if (on) g.renderOutline(getX() - 1, getY() - 1, 22, 22, RED);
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
        g.fill(VX, VY, VX + VW, VY + VH, alpha(0xFF08080A, a));
        g.renderOutline(VX, VY, VW, VH, alpha(0xFF2E2E2E, a));
        g.fill(VX, VY, VX + 3, VY + VH, alpha(RED, a));
        if (data == null) { s.text(g, "Cargando…", VX + 12, VY + 10, MUTED, a); return; }
        List<JsonObject> l = list();
        int free = 0; for (JsonObject o : l) if (state(o) == 0) free++;
        s.title(g, "DEPARTAMENTOS", VX + 12, VY + 9, 1.5f, TEXT, a);
        s.text(g, "Pisos enteros con vista · " + free + " libres de " + (l.size() - 1), VX + 12, VY + 30, MUTED, a);
        // ---- the towers in 3D, turning slowly: every flat a slab in its colour, the chosen one lit whole
        g.fill(PX, PY, PX + PS, PY + PS, alpha(0xFF0E0E11, a));
        g.renderOutline(PX, PY, PS, PS, alpha(0xFF2E2E2E, a));
        double yaw = now / 9000.0, pitch = 0.5, sc = PS / 400.0;
        float cx = PX + PS / 2f, cy = PY + PS * 0.74f;
        List<Quad> quads = new ArrayList<>();
        flat(quads, -150, -150, 150, 150, 0, yaw, pitch, sc, cx, cy, 0x30202026);   // the lots
        flat(quads, -27, -27, 27, 27, 0.2f, yaw, pitch, sc, cx, cy, 0x50303038);   // the square
        box(quads, -3, 0, -3, 4, 64, 4, yaw, pitch, sc, cx, cy, alpha(RED, 0.35f));   // the lift's tube
        for (int k = 1; k < CityPlan.MASSES.length && k < 8; k += 2) { int[] m = CityPlan.MASSES[k]; box(quads, m[0], 0, m[1], m[2] + 1, m[4], m[3] + 1, yaw, pitch, sc, cx, cy, 0x10FFFFFF); }
        var tw = NetClient.arr(data, "towers");
        for (int t = 0; t < tw.size(); t++) {
            var q = tw.get(t).getAsJsonArray();
            box(quads, q.get(0).getAsInt(), 0, q.get(1).getAsInt(), q.get(2).getAsInt() + 1, q.get(4).getAsInt(), q.get(3).getAsInt() + 1, yaw, pitch, sc, cx, cy, t == tower ? 0x30FFFFFF : 0x14FFFFFF);
        }
        for (JsonObject o : l) {
            int st = state(o); boolean on = NetClient.i(o, "id", -9) == sel;
            float x0 = NetClient.i(o, "x0", 0), z0 = NetClient.i(o, "z0", 0), x1 = NetClient.i(o, "x1", 0) + 1, z1 = NetClient.i(o, "z1", 0) + 1, y = NetClient.i(o, "y", 0);
            box(quads, x0, y, z0, x1, y + (on ? 8 : 2), z1, yaw, pitch, sc, cx, cy, alpha(col(st), on ? 0.85f : st == 1 ? 0.35f : 0.6f));
        }
        quads.sort((p, q) -> Float.compare(q.d(), p.d()));
        Matrix4f mt = g.pose().last().pose();
        var vc = g.bufferSource().getBuffer(RenderType.gui());
        RenderSystem.enableBlend();
        for (Quad q : quads) {
            int c = alpha(q.c(), a);
            for (int i = 0; i < 4; i++) vc.addVertex(mt, q.p()[i * 2], q.p()[i * 2 + 1], 0).setColor(c);
        }
        g.flush();
        for (int t = 0; t < tw.size(); t++) {   // each tower's name over it, turning with it
            var q = tw.get(t).getAsJsonArray();
            float[] p = pt((q.get(0).getAsInt() + q.get(2).getAsInt() + 1) / 2f, q.get(4).getAsInt() + 10, (q.get(1).getAsInt() + q.get(3).getAsInt() + 1) / 2f, yaw, pitch, sc, cx, cy);
            String nm = t < 4 ? "" + "ABCD".charAt(t) : OUT[t - 4];
            s.text(g, nm, Math.round(p[0]) - Minecraft().font.width(nm) / 2, Math.round(p[1]) - 4, t == tower ? TEXT : MUTED, a);
        }
        int lx = PX, ly = PY + PS + 6;
        for (Object[] k : new Object[][]{{RED, "libre"}, {0xFF606060, "vendido"}, {0xFFFFFFFF, "tuyo"}}) {
            g.fill(lx, ly + 1, lx + 6, ly + 7, alpha((Integer) k[0], a));
            s.text(g, (String) k[1], lx + 10, ly, MUTED, a);
            lx += 20 + Minecraft().font.width((String) k[1]);
        }
        // ---- the chosen tower's floors
        s.text(g, tname(tower), FX, VY + 90, RED, a);
        g.fill(FX, VY + 101, FX + FW, VY + 102, alpha(0xFF2E2E2E, a));
        if (floors(tower).isEmpty()) s.text(g, "Sin pisos.", FX, VY + 108, MUTED, a);
        // ---- the chosen flat
        g.fill(LX - 8, VY, LX - 7, VY + VH, alpha(0xFF2E2E2E, a));
        JsonObject c = chosen();
        if (c == null) { s.text(g, "Elegí una torre en el plano", LX, VY + 10, MUTED, a); s.text(g, "y después un piso.", LX, VY + 22, MUTED, a); return; }
        boolean isFree = NetClient.s(c, "owner", "").isEmpty();
        int id = NetClient.i(c, "id", -9), t = towerOf(c);
        s.title(g, id == -1 ? "ÁTICO · TORRE B" : tname(t) + " · PISO " + NetClient.i(c, "k", 0), LX, VY + 9, 1.1f, TEXT, a);
        int w = NetClient.i(c, "x1", 0) - NetClient.i(c, "x0", 0) + 1, d = NetClient.i(c, "z1", 0) - NetClient.i(c, "z0", 0) + 1;
        s.text(g, w + " × " + d + " bloques · piso entero, vacío", LX, VY + 28, SOFT, a);
        s.text(g, "A " + NetClient.i(c, "y", 0) + " bloques del suelo", LX, VY + 40, SOFT, a);
        s.text(g, t < 4 ? "Vista: la plaza y las parcelas" : "Vista: el centro y las parcelas", LX, VY + 52, SOFT, a);
        g.fill(LX, VY + 66, LX + LW, VY + 67, alpha(0xFF2E2E2E, a));
        if (id == -1 || !isFree) { s.text(g, id == -1 ? "No se vende." : "Dueño: " + NetClient.s(c, "owner", ""), LX, VY + 74, id == -1 ? MUTED : TEXT, a); return; }
        s.text(g, "Elegí cómo lo querés:", LX, VY + 74, MUTED, a);
        s.text(g, "PISO · " + NetClient.arr(data, "floors").get(Math.floorMod(fl, Math.max(1, NetClient.arr(data, "floors").size()))).getAsString(), LX, VY + 100, TEXT, a);
        s.text(g, "PAREDES · " + NetClient.arr(data, "walls").get(Math.floorMod(wl, Math.max(1, NetClient.arr(data, "walls").size()))).getAsString(), LX, VY + 138, TEXT, a);
        room(g, LX + 172, VY + 206, 62, now);   // a corner of it, as it will be
        s.text(g, "Se paga con diamantes guardados.", LX, VY + 230, MUTED, a);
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
