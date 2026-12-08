package com.rodsquare.network;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

/**
 * The floating menu over a parcel. Standing on a lot, a panel hangs in the air facing you: what the lot is, its
 * level and size, and two or three actions. Aim the crosshair at an action and press E (hold it for anything that
 * costs diamonds). Not aiming at it, E opens the inventory as always.
 */
public final class PlotHolo {
    record Opt(String label, String price, int color, boolean hold, Runnable act) {}

    static final float S = 0.022f;   // blocks per panel pixel
    static final int W = 128, ROW = 16;
    static boolean visible;
    static int ownKey = Integer.MIN_VALUE;
    static long ownAt;
    static long changeAt, holdStart, growAt;
    static int hover = -1, growI, growJ, growFrom, growTo;
    static boolean holding, fired;
    static Vec3 anchor;
    static String head = "", title = "";
    static int accent = Ui.YELLOW;
    static final List<String> info = new ArrayList<>();
    static final List<Opt> opts = new ArrayList<>();

    /** True when the lot in the panel is one you are looking at from the street, not the one under your feet. */
    static boolean fromStreet;

    /**
     * The lot the panel is about, from the lot map: the one under the player; or, standing in the street, the lot for
     * sale just in front of you. {kind, house, area, i, j, square x, square z, clan, size 1-3} or null.
     */
    static int[] lotHere(Minecraft mc) {
        Integer i = Plots.lotIndex(mc.player.getBlockX(), Plots.OX), j = Plots.lotIndex(mc.player.getBlockZ(), Plots.OZ);
        fromStreet = false;
        if (i == null || j == null) {   // in the street: a few steps ahead, where you are looking
            double yaw = Math.toRadians(mc.player.getYRot());
            for (double d = 1.5; d <= 5 && (i == null || j == null); d += 0.5) {
                i = Plots.lotIndex((int) Math.floor(mc.player.getX() - Math.sin(yaw) * d), Plots.OX);
                j = Plots.lotIndex((int) Math.floor(mc.player.getZ() + Math.cos(yaw) * d), Plots.OZ);
            }
            if (i == null || j == null) return null;
            fromStreet = true;
        }
        if (Plots.central(Plots.key(i, j))) return null;
        for (String part : NetworkMod.clientLots.split(";")) {
            String[] v = part.split(",");
            if (v.length >= 3 && v[0].equals(i.toString()) && v[1].equals(j.toString())) {
                int area = v.length > 4 ? Integer.parseInt(v[4]) : 16, kind = Integer.parseInt(v[2]);
                if (fromStreet && kind != 1 && kind != 4) return null;   // from the street only what is for sale speaks
                return new int[]{kind, v.length > 3 ? Integer.parseInt(v[3]) : 0, area, i, j,
                    v.length > 6 ? Integer.parseInt(v[5]) : (16 - area) / 2, v.length > 6 ? Integer.parseInt(v[6]) : (16 - area) / 2, v.length > 7 ? Integer.parseInt(v[7]) : 0, v.length > 8 ? Integer.parseInt(v[8]) : 0};
            }
        }
        return fromStreet ? null : new int[]{2, 0, 16, i, j, 0, 0, 0, 3};   // owned by someone and not in our map: show it as theirs
    }

    /** Selling asks for a longer hold than buying: it cannot be undone. */
    static long holdMs(Opt o) { return o.label().startsWith("VENDER") ? 1800 : 900; }

    static void act(int id) { PacketDistributor.sendToServer(new NetworkMod.Action(id, "")); }

    /** Builds the panel for this lot (called every tick). */
    static void model(Minecraft mc) {
        info.clear(); opts.clear();
        int[] lot = lotHere(mc);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        if (lot == null || lot[0] != 0) ownKey = Integer.MIN_VALUE;
        if (lot == null) { show(false); return; }
        int kind = lot[0], house = lot[1], area = lot[2];
        String casa = house > 0 ? "CASA " + String.format("%02d", house) : null;
        var me = NetClient.me;
        int risk = NHud.risk(), have = mc.player.getInventory().countItem(Items.DIAMOND) + NetClient.chestDia;
        if (kind == 0) {   // yours (or your clan's): this lot's own size, its next one, and what selling it gives back
            boolean clan = lot[7] == 1;
            int lvl = Math.max(1, lot[8]), next = lvl >= Plots.LOT_MAX ? 0 : Plots.upCost(lvl), nextArea = Plots.areaOf(lvl + 1), li = lot[3], lj = lot[4];
            head = clan ? "LOTE DEL CLAN" : "TU LOTE"; title = area + "×" + area; accent = Ui.YELLOW;
            info.add(next > 0 ? "PUEDE CRECER A " + nextArea + "×" + nextArea : "LOTE COMPLETO");
            info.add(risk > 0 ? risk + " SIN GUARDAR" : "TODO GUARDADO");
            if (risk > 0) opts.add(new Opt("GUARDAR LO QUE TRAJE", "", Ui.RED, true, () -> NetClient.send("secure", null)));
            if (next > 0) opts.add(new Opt("AGRANDAR " + nextArea + "×" + nextArea, String.valueOf(next), Ui.YELLOW, true, () -> NetClient.send("houseUp", java.util.Map.of("clan", clan, "i", li, "j", lj))));
            opts.add(new Opt("MAPA Y MÁS", "", Ui.SOFT, false, () -> mc.setScreen(new CityMapScreen())));
            opts.add(new Opt("VENDER LOTE", "+" + Plots.sellValue(lvl), Ui.SOFT, true, () -> NetClient.send("sellLot", java.util.Map.of("clan", clan, "i", li, "j", lj))));
            // inside your own lot the menu is in the way while you build: it shows for a moment when you step in, and after that only while you crouch
            long nowMs = Util.getMillis();
            int here = li * 4096 + lj;
            if (here != ownKey) { ownKey = here; ownAt = nowMs; }
            if (!fromStreet && nowMs - ownAt > 6000 && !mc.player.isShiftKeyDown() && risk == 0) { show(false); return; }
        } else if (kind == 1) {   // for sale
            boolean first = pi.myLots() == 0;
            int li = lot[3], lj = lot[4];
            head = "EN VENTA"; title = casa != null ? casa : first ? "LOTE LIBRE" : "LOTE VECINO"; accent = Ui.YELLOW;
            info.add(fromStreet ? "8×8 EN EL MEDIO DEL LOTE" : "8×8 DONDE ESTÁS PARADO");
            info.add("TENÉS " + have + " ◆");
            opts.add(new Opt(first ? "COMPRAR" + (fromStreet ? "" : " ACÁ") : "SUMAR LOTE", String.valueOf(Plots.LOT_PRICE), Ui.YELLOW, true,
                fromStreet ? () -> NetClient.send("buyLot", java.util.Map.of("i", li, "j", lj, "x", 8, "z", 8, "clan", false)) : () -> act(NetworkMod.BUY_LOT)));
            opts.add(new Opt("ELEGIR EN EL MAPA", "", Ui.SOFT, false, () -> mc.setScreen(new CityMapScreen())));
        } else if (kind == 4) {   // free, but it does not touch your lots
            head = "EN VENTA"; title = "LOTE LIBRE"; accent = Ui.SOFT;
            info.add("NO TOCA TUS LOTES");
            info.add("SUMÁ UNO PEGADO A LOS TUYOS");
            opts.add(new Opt("VER EL MAPA", "", Ui.SOFT, false, () -> mc.setScreen(new CityMapScreen())));
        } else if (kind == 3) {   // a neighbour next to yours: they move, you grow
            head = "LOTE VECINO"; title = pi.host().isEmpty() ? "OCUPADO" : pi.host().toUpperCase(); accent = Ui.RED;
            info.add("SU CASA SE MUDA ENTERA");
            opts.add(new Opt("MUDAR Y SUMAR", String.valueOf(Plots.LOT_PRICE), Ui.RED, true, () -> act(NetworkMod.BUY_LOT)));
        } else {   // someone else's
            head = "CASA DE"; title = pi.host().isEmpty() ? "UN VECINO" : pi.host().toUpperCase(); accent = Ui.SOFT;
            info.add(area + "×" + area + (casa != null ? " · " + casa : ""));
        }
        show(true);
        // where it floats: over the lot's centre (over its sign, seen from the street), pushed away when you're close so it stays in front of you
        int[] sp = Plots.signSpot(Plots.key(lot[3], lot[4]));
        Vec3 c = fromStreet ? new Vec3(Plots.lotX(lot[3]) + sp[0] + 0.5, Plots.GROUND + 3.1, Plots.lotZ(lot[4]) + sp[1] + 0.5)
            : new Vec3(Plots.lotX(lot[3]) + lot[5] + area / 2.0, Plots.GROUND + 2.7, Plots.lotZ(lot[4]) + lot[6] + area / 2.0);
        Vec3 p = mc.player.position();
        Vec3 d = new Vec3(c.x - p.x, 0, c.z - p.z);
        double dist = d.length();
        Vec3 target = dist < 3.4 ? new Vec3(p.x, c.y, p.z).add(dist < 0.1 ? new Vec3(0, 0, 3.4) : d.scale(3.4 / dist)) : c;
        anchor = anchor == null || anchor.distanceTo(target) > 12 ? target : anchor.lerp(target, 0.12);
    }

    static void show(boolean v) {
        if (v != visible) { visible = v; changeAt = Util.getMillis(); hover = -1; }
    }

    static int rows() { return 2 + info.size() + opts.size(); }
    static int height() { return 8 + 10 + 16 + info.size() * 11 + 6 + opts.size() * (ROW + 3) + 4; }
    static int optTop(int i) { return 8 + 10 + 16 + info.size() * 11 + 6 + i * (ROW + 3); }

    static float alpha(long now) {
        float t = (now - changeAt) / 300f;
        return visible ? Ui.easeOut(t) : 1 - Ui.easeOut(t);
    }

    // ------------------------------------------------------------------ world

    static void quad(VertexConsumer v, Matrix4f m, float x0, float y0, float x1, float y1, int argb) {
        float[][] c = {{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}};
        for (int k = 0; k < 4; k++) v.addVertex(m, c[k][0], c[k][1], 0).setColor(argb).setLight(0xF000F0);
        for (int k = 3; k >= 0; k--) v.addVertex(m, c[k][0], c[k][1], 0).setColor(argb).setLight(0xF000F0);
    }

    /** Where each lot ends, in the world, only for you: your lots in gold, the ones for sale next to you in white. A low wall of light that fades upward. */
    static void borders(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.level.dimension() != Plots.WORLD || NetworkMod.clientLots.isEmpty()) return;
        Vec3 cp = e.getCamera().getPosition();
        long now = Util.getMillis();
        float pulse = 0.75f + 0.25f * (float) Math.sin(now / 500.0);
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer v = buf.getBuffer(RenderType.lightning());
        Matrix4f m = e.getPoseStack().last().pose();
        boolean any = false;
        for (String part : NetworkMod.clientLots.split(";")) {
            if (part.startsWith("H")) continue;
            String[] p = part.split(",");
            if (p.length < 5) continue;
            int kind = Integer.parseInt(p[2]);
            if (kind != 0 && kind != 1) continue;
            int i = Integer.parseInt(p[0]), j = Integer.parseInt(p[1]), area = Integer.parseInt(p[4]);
            int sx = p.length > 6 ? Integer.parseInt(p[5]) : (16 - area) / 2, sz = p.length > 6 ? Integer.parseInt(p[6]) : (16 - area) / 2;
            float x0 = Plots.lotX(i) + (kind == 0 ? sx : 0), z0 = Plots.lotZ(j) + (kind == 0 ? sz : 0), sd = kind == 0 ? area : Plots.LOT;
            double dx = x0 + sd / 2 - mc.player.getX(), dz = z0 + sd / 2 - mc.player.getZ();
            if (dx * dx + dz * dz > (kind == 0 ? 64 * 64 : 28 * 28)) continue;
            if (kind == 0 && Math.abs(dx) < sd / 2 + 1 && Math.abs(dz) < sd / 2 + 1) continue;   // standing in it, building: out of the way (the ground lines stay)
            int rgb = kind == 0 ? 0xE8B830 : 0xF4F4F2, al = (int) ((kind == 0 ? 220 : 150) * pulse);
            float y0 = Plots.GROUND + 1.02f, y1 = y0 + (kind == 0 ? 1.4f : 0.8f);
            float[][] ed = {{x0, z0, x0 + sd, z0}, {x0 + sd, z0, x0 + sd, z0 + sd}, {x0 + sd, z0 + sd, x0, z0 + sd}, {x0, z0 + sd, x0, z0}};
            for (float[] q : ed) {
                float ax = (float) (q[0] - cp.x), az = (float) (q[1] - cp.z), bx = (float) (q[2] - cp.x), bz = (float) (q[3] - cp.z), ly = (float) (y0 - cp.y), hy = (float) (y1 - cp.y);
                int lo = al << 24 | rgb, hi = rgb;   // bright at the ground, nothing at the top
                v.addVertex(m, ax, ly, az).setColor(lo); v.addVertex(m, bx, ly, bz).setColor(lo); v.addVertex(m, bx, hy, bz).setColor(hi); v.addVertex(m, ax, hy, az).setColor(hi);
                v.addVertex(m, ax, hy, az).setColor(hi); v.addVertex(m, bx, hy, bz).setColor(hi); v.addVertex(m, bx, ly, bz).setColor(lo); v.addVertex(m, ax, ly, az).setColor(lo);
                any = true;
            }
        }
        if (any) buf.endBatch(RenderType.lightning());
    }

    static void render(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        float a = alpha(now);
        if (anchor == null || a <= 0.02f || mc.player == null) return;
        Camera cam = e.getCamera();
        PoseStack ps = e.getPoseStack();
        Vec3 cp = cam.getPosition();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        ps.pushPose();
        float bob = (float) Math.sin(now / 600.0) * 0.04f;
        ps.translate(anchor.x - cp.x, anchor.y - cp.y + bob, anchor.z - cp.z);
        ps.mulPose(cam.rotation());
        float pop = 0.85f + 0.15f * Ui.back(Math.min(1, (now - changeAt) / 350f));
        ps.scale(S * pop, -S * pop, S * pop);
        int h = height();
        ps.translate(-W / 2f, -h / 2f, 0);
        Matrix4f m = ps.last().pose();
        VertexConsumer v = buf.getBuffer(RenderType.textBackgroundSeeThrough());
        quad(v, m, 0, 0, W, h, Ui.alpha(0xEE070707, a));
        quad(v, m, 0, 0, 3, h, Ui.alpha(accent, a));
        quad(v, m, 0, h - 1, W, h, Ui.alpha(0xFF2E2E2E, a));
        for (int i = 0; i < opts.size(); i++) {
            Opt o = opts.get(i);
            int y = optTop(i);
            boolean hot = i == hover;
            quad(v, m, 8, y, W - 8, y + ROW, Ui.alpha(hot ? 0xFF202020 : 0xFF141414, a));
            quad(v, m, 8, y, 10, y + ROW, Ui.alpha(o.color(), a * (hot ? 1 : 0.6f)));
            if (hot && o.hold() && holding && !fired) {
                float f = Math.min(1, (now - holdStart) / (float) holdMs(o));
                quad(v, m, 10, y + ROW - 2, 10 + (W - 18) * f, y + ROW, Ui.alpha(o.color(), a));
            }
        }
        buf.endBatch(RenderType.textBackgroundSeeThrough());
        Font font = mc.font;
        int ta = Math.max(4, (int) (a * 255)) << 24;
        font.drawInBatch(ClientEvents.vt(head), 8, 7, ta | (accent & 0xFFFFFF), false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
        ps.pushPose();
        ps.translate(8, 18, 0);
        ps.scale(1.5f, 1.5f, 1);
        font.drawInBatch(ClientEvents.vt(title), 0, 0, ta | 0xF4F4F2, false, ps.last().pose(), buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
        ps.popPose();
        java.util.List<float[]> gems = new java.util.ArrayList<>();   // where a diamond goes: after a count, before a price
        for (int i = 0; i < info.size(); i++) {
            String line = info.get(i);
            boolean gem = line.endsWith(" ◆");
            if (gem) line = line.substring(0, line.length() - 2);
            font.drawInBatch(ClientEvents.vt(line), 8, 34 + i * 11, ta | 0xC9C9C4, false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            if (gem) gems.add(new float[]{8 + font.width(ClientEvents.vt(line)) + 3, 33 + i * 11});
        }
        for (int i = 0; i < opts.size(); i++) {
            Opt o = opts.get(i);
            int y = optTop(i) + 4;
            boolean hot = i == hover;
            font.drawInBatch(ClientEvents.vt(o.label()), 15, y, ta | (hot ? 0xF4F4F2 : 0xC9C9C4), false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            if (!o.price().isEmpty()) {
                String pr = o.price();   // the number, and Minecraft's own diamond before it (not the word)
                int pw = font.width(ClientEvents.vt(pr));
                font.drawInBatch(ClientEvents.vt(pr), W - 12 - pw, y, ta | 0x00E5FF, false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
                gems.add(new float[]{W - 12 - pw - 12, y - 1});
            }
        }
        buf.endBatch();
        if (!gems.isEmpty()) {   // the item's own texture, on quads that are seen through walls like the words are
            RenderType gemType = RenderType.textSeeThrough(GEM);
            VertexConsumer gv = buf.getBuffer(gemType);
            int gc = Ui.alpha(0xFFFFFFFF, a);
            for (float[] q : gems) {
                float gx = q[0], gy = q[1], gs = 9;
                float[][] c = {{gx, gy, 0, 0}, {gx, gy + gs, 0, 1}, {gx + gs, gy + gs, 1, 1}, {gx + gs, gy, 1, 0}};
                for (int k = 0; k < 4; k++) gv.addVertex(m, c[k][0], c[k][1], -0.01f).setColor(gc).setUv(c[k][2], c[k][3]).setLight(0xF000F0);
                for (int k = 3; k >= 0; k--) gv.addVertex(m, c[k][0], c[k][1], -0.01f).setColor(gc).setUv(c[k][2], c[k][3]).setLight(0xF000F0);
            }
            buf.endBatch(gemType);
        }
        ps.popPose();
    }

    static final net.minecraft.resources.ResourceLocation GEM = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/item/diamond.png");

    // ------------------------------------------------------------------ aim (HUD pass) and input (tick)

    /** Which action the crosshair is on, worked out in screen space; plus the key hint under the crosshair. */
    static void hud(GuiGraphics g, Minecraft mc, long now) {
        hover = -1;
        if (!visible || anchor == null || mc.screen != null || opts.isEmpty()) return;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 rel = anchor.subtract(cam.getPosition());
        double yaw = Math.toRadians(cam.getYRot()), pitch = Math.toRadians(cam.getXRot());
        Vec3 f = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 r = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)), u = r.cross(f);
        double z = rel.dot(f);
        if (z < 0.6) return;
        double tan = Math.tan(Math.toRadians(ClientEvents.Game.lastFov) / 2);
        float H = g.guiHeight(), Wd = g.guiWidth();
        double pxPerBlock = H / 2 / (z * tan);
        double cx = Wd / 2 + rel.dot(r) / z / tan * H / 2, cy = H / 2 - rel.dot(u) / z / tan * H / 2;
        double scale = S * pxPerBlock;   // screen px per panel px
        double lx = (Wd / 2 - cx) / scale + W / 2.0, ly = (H / 2 - cy) / scale + height() / 2.0;
        if (lx < 8 || lx > W - 8) return;
        for (int i = 0; i < opts.size(); i++) if (ly >= optTop(i) && ly < optTop(i) + ROW) hover = i;
        if (hover < 0) return;
        Opt o = opts.get(hover);
        String hint = o.hold() ? "MANTENÉ E" : "E";
        int hx = Math.round(Wd / 2) + 10, hy = Math.round(H / 2) + 8;
        g.fill(hx, hy, hx + Ui.width(hint, 1) + 8, hy + 11, 0xE0070707);
        Ui.label(g, hint, hx + 4, hy + 2, 1f, o.color());
    }

    static void input(Minecraft mc) {
        long now = Util.getMillis();
        if (mc.player == null || mc.level == null || mc.level.dimension() != Plots.WORLD) { show(false); return; }
        model(mc);
        if (mc.screen != null || hover < 0 || hover >= opts.size()) { if (!mc.options.keyInventory.isDown()) holding = false; return; }
        Opt o = opts.get(hover);
        while (mc.options.keyInventory.consumeClick()) if (!holding) { holding = true; fired = false; holdStart = now; }
        boolean down = mc.options.keyInventory.isDown();
        if (holding && !fired && (!o.hold() || down && now - holdStart > holdMs(o))) {
            fired = true;
            o.act().run();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(o.hold() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.UI_BUTTON_CLICK.value(), o.hold() ? 1.4f : 1.2f, 0.5f));
        }
        if (holding && !down) {
            holding = false;
            if (!fired && o.hold() && now - holdStart < 250) mc.setScreen(new InventoryScreen(mc.player));   // a tap was meant for the inventory
        }
    }

    static void grow(int i, int j, int from, int to) { growI = i; growJ = j; growFrom = from; growTo = to; growAt = Util.getMillis(); }
}
