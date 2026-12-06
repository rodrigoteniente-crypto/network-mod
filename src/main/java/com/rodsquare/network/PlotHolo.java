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
    static long changeAt, holdStart, growAt;
    static int hover = -1, growI, growJ, growFrom, growTo;
    static boolean holding, fired;
    static Vec3 anchor;
    static String head = "", title = "";
    static int accent = Ui.YELLOW;
    static final List<String> info = new ArrayList<>();
    static final List<Opt> opts = new ArrayList<>();

    /** Lot under the player from the lot map: {kind, house, area, i, j, square x, square z, clan} or null. */
    static int[] lotHere(Minecraft mc) {
        Integer i = Plots.lotIndex(mc.player.getBlockX(), Plots.OX), j = Plots.lotIndex(mc.player.getBlockZ(), Plots.OZ);
        if (i == null || j == null || Plots.central(Plots.key(i, j))) return null;
        for (String part : NetworkMod.clientLots.split(";")) {
            String[] v = part.split(",");
            if (v.length >= 3 && v[0].equals(i.toString()) && v[1].equals(j.toString())) {
                int area = v.length > 4 ? Integer.parseInt(v[4]) : 16;
                return new int[]{Integer.parseInt(v[2]), v.length > 3 ? Integer.parseInt(v[3]) : 0, area, i, j,
                    v.length > 6 ? Integer.parseInt(v[5]) : (16 - area) / 2, v.length > 6 ? Integer.parseInt(v[6]) : (16 - area) / 2, v.length > 7 ? Integer.parseInt(v[7]) : 0};
            }
        }
        return new int[]{2, 0, 16, i, j, 0, 0, 0};   // owned by someone and not in our map: show it as theirs
    }

    static void act(int id) { PacketDistributor.sendToServer(new NetworkMod.Action(id, "")); }

    /** Builds the panel for this lot (called every tick). */
    static void model(Minecraft mc) {
        info.clear(); opts.clear();
        int[] lot = lotHere(mc);
        NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
        if (lot == null) { show(false); return; }
        int kind = lot[0], house = lot[1], area = lot[2];
        String casa = house > 0 ? "CASA " + String.format("%02d", house) : null;
        var me = NetClient.me;
        int risk = NHud.risk(), have = mc.player.getInventory().countItem(Items.DIAMOND);
        if (kind == 0) {   // yours (or your clan's)
            boolean clan = lot[7] == 1;
            var ch = NetClient.obj(me, "clanHome");
            int lvl = clan && ch != null ? NetClient.i(ch, "level", 0) : NetClient.i(me, "level", 0), next = clan && ch != null ? NetClient.i(ch, "next", 0) : NetClient.i(me, "next", 0);
            int nextArea = Math.min(16, 8 + 2 * (lvl + 1));
            head = clan ? "CASA DEL CLAN" : "TU CASA"; title = casa != null ? casa : clan ? "DEL CLAN" : "TU LOTE"; accent = Ui.YELLOW;
            info.add("NIVEL " + lvl + " · " + area + "×" + area);
            info.add(risk > 0 ? risk + " SIN GUARDAR" : "TODO GUARDADO");
            if (risk > 0) opts.add(new Opt("GUARDAR LO QUE TRAJE", String.valueOf(Loot.FEE), Ui.RED, true, () -> NetClient.send("secure", null)));
            if (next > 0) opts.add(new Opt(nextArea > area ? "AGRANDAR A " + nextArea + "×" + nextArea : "MEJORAR · +1 LOTE", String.valueOf(next), Ui.YELLOW, true, () -> NetClient.send("houseUp", java.util.Map.of("clan", clan))));
            opts.add(new Opt("MAPA Y MÁS", "", Ui.SOFT, false, () -> mc.setScreen(new CityMapScreen())));
        } else if (kind == 1) {   // for sale
            boolean first = pi.myLots() == 0;
            int price = first ? Plots.HOME_PRICE : Plots.LOT_PRICE;
            head = "EN VENTA"; title = casa != null ? casa : first ? "LOTE LIBRE" : "LOTE VECINO"; accent = Ui.YELLOW;
            info.add(first ? "8×8 DONDE ESTÁS PARADO" : "SE SUMA A TU CASA");
            info.add("TENÉS " + have + " DIAMANTES");
            opts.add(new Opt(first ? "COMPRAR ACÁ" : "SUMAR LOTE", String.valueOf(price), Ui.YELLOW, true, () -> act(NetworkMod.BUY_LOT)));
            opts.add(new Opt("ELEGIR EN EL MAPA", "", Ui.SOFT, false, () -> mc.setScreen(new CityMapScreen())));
        } else if (kind == 3) {   // a neighbour next to yours: they move, you grow
            head = "LOTE VECINO"; title = pi.host().isEmpty() ? "OCUPADO" : pi.host().toUpperCase(); accent = Ui.RED;
            info.add("SU CASA SE MUDA ENTERA");
            opts.add(new Opt("MUDAR Y SUMAR", String.valueOf(Plots.LOT_PRICE), Ui.RED, true, () -> act(NetworkMod.BUY_LOT)));
        } else {   // someone else's
            head = "CASA DE"; title = pi.host().isEmpty() ? "UN VECINO" : pi.host().toUpperCase(); accent = Ui.SOFT;
            info.add(area + "×" + area + (casa != null ? " · " + casa : ""));
        }
        show(true);
        // where it floats: over the lot's centre, pushed away when you're close so it stays in front of you
        Vec3 c = new Vec3(Plots.lotX(lot[3]) + lot[5] + area / 2.0, Plots.GROUND + 2.7, Plots.lotZ(lot[4]) + lot[6] + area / 2.0), p = mc.player.position();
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
                float f = Math.min(1, (now - holdStart) / 900f);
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
        for (int i = 0; i < info.size(); i++) font.drawInBatch(ClientEvents.vt(info.get(i)), 8, 34 + i * 11, ta | 0xC9C9C4, false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
        for (int i = 0; i < opts.size(); i++) {
            Opt o = opts.get(i);
            int y = optTop(i) + 4;
            boolean hot = i == hover;
            font.drawInBatch(ClientEvents.vt(o.label()), 15, y, ta | (hot ? 0xF4F4F2 : 0xC9C9C4), false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            if (!o.price().isEmpty()) {
                String pr = o.price() + " DIAMANTES";
                font.drawInBatch(ClientEvents.vt(pr), W - 12 - font.width(ClientEvents.vt(pr)), y, ta | 0x00E5FF, false, m, buf, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            }
        }
        buf.endBatch();
        ps.popPose();
    }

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
        if (holding && !fired && (!o.hold() || down && now - holdStart > 900)) {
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
