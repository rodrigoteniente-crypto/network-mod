package com.rodsquare.network;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The in-game HUD, drawn to the "HUD en el juego" design (1600x900 artboard): values in design pixels are scaled by
 * k = screen width / 1600. VT323 is a size-10 TTF, so a font of N design px is drawn at N*k/10.
 */
public final class NHud {
    static final int INK = 0xFF070707, PANEL = 0xFF141414, LINE = 0xFF2E2E2E, TEXT = 0xFFF4F4F2, SOFT = 0xFFC9C9C4, BODY = 0xFFE4E4E0, DIM = 0xFF9A9A96,
        CYAN = 0xFF00E5FF, RED = 0xFFFF1F3D, GREEN = 0xFF53FC18;
    static float k = 1;
    static Minecraft mc;
    static GuiGraphics g;

    static int p(float v) { return Math.round(v * k); }
    static int a(int c, float f) { return Ui.alpha(c, f); }
    static Component vt(String s) { return ClientEvents.vt(s); }
    static float w(String s, float px) { return mc.font.width(vt(s)) * px * k / 10f; }

    /** Text with its top-left at (x, y) in screen units. */
    static void t(String s, float x, float y, float px, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        float sc = px * k / 10f;
        g.pose().scale(sc, sc, 1);
        g.drawString(mc.font, vt(s), 0, 0, color, false);
        g.pose().popPose();
    }

    static void fill(float x, float y, float w, float h, int c) { g.fill(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h), c); }
    static void frame(float x, float y, float w, float h, float th, int c) {
        fill(x, y, w, th, c); fill(x, y + h - th, w, th, c); fill(x, y, th, h, c); fill(x + w - th, y, th, h, c);
    }

    /** Words wrapped to a width; returns the lines. */
    static List<String> wrap(String s, float px, float width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String next = line.length() == 0 ? word : line + " " + word;
            if (w(next, px) > width && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(word); }
            else line = new StringBuilder(next);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** Text where [X] becomes an inverted key chip. Returns the drawn width. */
    static float rich(String s, float x, float y, float px, int color) {
        float cx = x;
        for (String part : s.split("(?=\\[)|(?<=\\])")) {
            if (part.startsWith("[") && part.endsWith("]")) {
                String key = part.substring(1, part.length() - 1);
                float kw = w(key, px) + p(10);
                fill(cx, y - p(1), kw, px * k * 1.05f, TEXT);
                t(key, cx + p(5), y, px, INK);
                cx += kw;
            } else { t(part, cx, y, px, color); cx += w(part, px); }
        }
        return cx - x;
    }

    /** A 1-unit pixel line on a 16-unit icon grid. */
    static void seg(float ox, float oy, float s, float x1, float y1, float x2, float y2, int c) {
        int n = (int) Math.max(2, Math.hypot(x2 - x1, y2 - y1) * 3);
        float th = Math.max(1, 1.4f * s);
        for (int i = 0; i <= n; i++) {
            float f = i / (float) n;
            fill(ox + (x1 + (x2 - x1) * f) * s - th / 2, oy + (y1 + (y2 - y1) * f) * s - th / 2, th, th, c);
        }
    }

    static void diamondIcon(float x, float y, float size, int c) {
        float s = size / 16f;
        seg(x, y, s, 4.5f, 2.5f, 11.5f, 2.5f, c); seg(x, y, s, 11.5f, 2.5f, 14.5f, 6.5f, c); seg(x, y, s, 14.5f, 6.5f, 8, 14, c);
        seg(x, y, s, 8, 14, 1.5f, 6.5f, c); seg(x, y, s, 1.5f, 6.5f, 4.5f, 2.5f, c); seg(x, y, s, 1.5f, 6.5f, 14.5f, 6.5f, c);
    }

    static void item(net.minecraft.world.item.Item it, float x, float y, float size) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderItem(new ItemStack(it), 0, 0);
        g.pose().popPose();
    }

    /** You, bottom right, like in the inventory. */
    static void avatar() {
        int bw = Math.max(48, p(150)), bh = Math.max(72, p(230));
        int x1 = g.guiWidth() - p(24), y1 = g.guiHeight() - p(24), x0 = x1 - bw, y0 = y1 - bh;
        net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x1, y1 - p(26), Math.max(24, p(90)), 0.0625f, x0 + bw / 2f, y0 + bh / 3f, mc.player);
        String n = mc.player.getGameProfile().getName().toUpperCase();
        float nw = w(n, 18) + p(16);
        fill(x1 - bw / 2f - nw / 2, y1 - p(22), nw, p(22), a(INK, 0.72f));
        t(n, x1 - bw / 2f - nw / 2 + p(8), y1 - p(20), 18, TEXT);
    }

    static void plotIcon(float x, float y, float size, int c) {
        float s = size / 16f;
        frame(x + 2.5f * s - 0.7f * s, y + 2.5f * s - 0.7f * s, 11 * s + 1.4f * s, 11 * s + 1.4f * s, Math.max(1, 1.4f * s), c);
        frame(x + 5.5f * s - 0.7f * s, y + 5.5f * s - 0.7f * s, 5 * s + 1.4f * s, 5 * s + 1.4f * s, Math.max(1, 1.4f * s), c);
    }

    // ------------------------------------------------------------------ draw

    static void draw(GuiGraphics gg, Minecraft m, long now) {
        g = gg; mc = m;
        k = Math.max(0.3f, g.guiWidth() / 1600f);
        int W = g.guiWidth(), H = g.guiHeight();
        // soft top/bottom shade
        g.fillGradient(0, 0, W, Math.round(H * 0.28f), a(INK, 0.35f), 0);
        g.fillGradient(0, Math.round(H * 0.72f), W, H, 0, a(INK, 0.4f));
        markers(now);
        minimap();
        signal(now);
        card(now);
        float bottom = stats();
        toast(now, bottom + p(12));
        crosshair();
        hotbar();
        avatar();
        friends(now);
        PlotHolo.hud(g, mc, now);
        if (tutorialAt > 0 && now > tutorialAt && mc.screen == null && ClientEvents.appear(now) >= 1) { tutorialAt = 0; mc.setScreen(new TutorialScreen()); }
        if (pozoTutorialAt > 0 && now > pozoTutorialAt && mc.screen == null && ClientEvents.appear(now) >= 1) { pozoTutorialAt = 0; mc.setScreen(new TutorialScreen(1)); }
    }

    static long tutorialAt, pozoTutorialAt;

    static void claimed(int house) {
        if (mc == null) mc = Minecraft.getInstance();
        NetworkMod.toasts.add(new NetworkMod.Toast(0xFFD23F, "PARCELAS · TU CASA", (house > 0 ? "CASA " + String.format("%02d", house) : "TU LOTE") + "|Desde ahora, parado acá adentro MANTENÉ [E] para asegurar tu botín."));
    }

    /** In the pozo, near a terminal you haven't found: signal bars that fill as you get closer. */
    static void signal(long now) {
        if (now - NetClient.signalAt > 2500 || NetClient.signal <= 0) return;
        float x = p(24), y = p(24) + Math.max(72, p(220)) + p(40), s = NetClient.signal;
        fill(x, y, p(200), p(30), a(INK, 0.72f));
        fill(x, y, p(4), p(30), Ui.BONE);
        t("SEÑAL DE TERMINAL", x + p(14), y + p(7), 18, SOFT);
        for (int i = 0; i < 5; i++) {
            boolean on = s > i / 5f;
            float bh = p(6 + i * 3), bx = x + p(150) + i * p(9);
            fill(bx, y + p(24) - bh, p(6), bh, on ? a(Ui.BONE, 0.6f + 0.4f * (float) Math.sin(now / (120.0 + 400 * (1 - s)))) : LINE);
        }
    }

    /** Friends and clan mates online, as small faces above your avatar. */
    static void friends(long now) {
        if (!Settings.friendsHud || MapData.TRACKS.isEmpty()) return;
        int size = Math.max(10, p(36)), gap = p(6);
        float x = g.guiWidth() - p(24) - size, y = g.guiHeight() - p(24) - Math.max(72, p(230)) - size - p(10);
        int n = 0;
        for (MapData.Track t : MapData.TRACKS.values()) {
            if (n >= 5) break;
            float yy = y - n * (size + gap);
            fill(x - 1, yy - 1, size + 2, size + 2, t.clan ? Ui.YELLOW : CYAN);
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, MapData.skin(t.uuid), Math.round(x), Math.round(yy), size);
            String where = t.dim.contains("overworld") ? "POZO" : t.dim.contains("parcelas") ? "PARCELAS" : t.dim.contains("lobby") ? "CIUDAD" : "";
            String lbl = t.name.toUpperCase() + (where.isEmpty() ? "" : " · " + where);
            float lw = w(lbl, 16) + p(10);
            fill(x - lw - p(4), yy + size / 2f - p(10), lw, p(20), a(INK, 0.7f));
            t(lbl, x - lw + p(1), yy + size / 2f - p(8), 16, SOFT);
            n++;
        }
    }

    /** Top-left: map with a north tab, then route and coordinates. */
    static void minimap() {
        float x = p(24), y = p(24), s = p(176);
        fill(x, y, s, s, PANEL);
        float in = p(2);
        if (WorldMap.usable(mc)) WorldMap.draw(g, Math.round(x + in), Math.round(y + in), Math.round(s - 2 * in), Math.round(s - 2 * in), mc.player.getX(), mc.player.getZ(), 1f, false);
        else lobbyMap(x + in, y + in, s - 2 * in);
        frame(x, y, s, s, p(2), TEXT);
        float nw = w("N", 20) + p(12);
        fill(x + s / 2 - nw / 2, y - p(12), nw, p(20), INK);
        t("N", x + s / 2 - w("N", 20) / 2, y - p(11), 20, TEXT);
        // info box
        String route = ClientEvents.route(mc).replace(" // ", " · ");
        String coords = "X " + mc.player.getBlockX() + "  Y " + mc.player.getBlockY() + "  Z " + mc.player.getBlockZ();
        float by = y + s + p(8), bw = Math.max(w(route, 20), Math.max(w(coords, 20), w("N MENÚ · M MAPA", 20))) + p(16);
        fill(x, by, bw, p(4 + 22 * 3 + 4), a(INK, 0.72f));
        t(route, x + p(8), by + p(4), 20, TEXT);
        t(coords, x + p(8), by + p(26), 20, SOFT);
        t("N MENÚ · M MAPA", x + p(8), by + p(48), 20, DIM);
    }

    /** The design's stylised plan of the lobby, with the three destinations and you. */
    static void lobbyMap(float x, float y, float s) {
        float u = s / 44f;
        int[][] r = {{0, 0, 44, 44, 0xFF1A1917}, {4, 4, 36, 36, 0xFF24221E}, {8, 8, 10, 10, 0xFF3A362F}, {26, 8, 10, 10, 0xFF3A362F},
            {8, 26, 10, 10, 0xFF3A362F}, {26, 26, 10, 10, 0xFF3A362F}, {20, 4, 4, 36, 0xFF2E2C27}, {4, 20, 36, 4, 0xFF2E2C27}};
        for (int[] q : r) fill(x + q[0] * u, y + q[1] * u, q[2] * u, q[3] * u, q[4]);
        // destinations, placed by their real direction from the plaza
        for (int i = 0; i < 3; i++) {
            float dx = (Lobby.PORTALS[i][0] - (float) CityPlan.SPAWN_X) / 110f, dz = (Lobby.PORTALS[i][1] - (float) CityPlan.SPAWN_Z) / 110f;
            fill(x + (21 + dx * 18) * u - 1.5f * u, y + (22 + dz * 18) * u - 1.5f * u, 3 * u, 3 * u, 0xFF000000 | CityPlan.RGB[i]);
        }
        float px = (float) ((mc.player.getX() - CityPlan.SPAWN_X) / 110f * 18), pz = (float) ((mc.player.getZ() - CityPlan.SPAWN_Z) / 110f * 18);
        float cx = x + Mth.clamp(22 + px, 3, 41) * u, cy = y + Mth.clamp(22 + pz, 3, 41) * u;
        double yaw = Math.toRadians(mc.player.getYRot());
        float fx = (float) -Math.sin(yaw), fz = (float) Math.cos(yaw);
        for (int i = 0; i <= 6; i++) for (int j = -i / 2; j <= i / 2; j++) {   // a little triangle pointing where you look
            float back = (3 - i * 0.5f) * u, side = j * u * 0.5f;
            fill(cx + fx * back - fz * side, cy + fz * back + fx * side, Math.max(1, u * 0.6f), Math.max(1, u * 0.6f), TEXT);
        }
    }

    // ------------------------------------------------------------------ tutorial

    record Step(String title, String body, String chip, String action, int target) {}
    static final Step[] STEPS = {
        new Step("BIENVENIDO", "NETWORK es la ciudad de la comunidad de rodsquare.", "N", "Abrí el menú", -1),
        new Step("EL MAPA", "Marcá lugares, dibujá y pegá imágenes.", "M", "Abrí el mapa", -1),
        new Step("EL CICLO", "Explorar, lootear, diamantes, regresar, asegurar, mejorar tu casa.", "N", "Mirá EL POZO", -1),
        new Step("TU CASA", "En PARCELAS hay 30 casas en venta. Ahí asegurás lo que traés.", "CAMINÁ", "Seguí el marcador PARCELAS", 2),
        new Step("EL POZO", "Tirate al pozo del callejón y elegí dónde aparecer.", "CAMINÁ", "Seguí el marcador EL POZO", 0)};
    static final Step NO_LOT = new Step("ELEGÍ TU CASA", "Las casas con bandera amarilla están en venta. Entrá a la que quieras: cuesta 5 diamantes.", "E", "Mantené adentro de la casa", -1);
    static long plotAt;

    static int step = -1;
    static long stepAt, doneAt;

    static Path file() { return mc.gameDirectory.toPath().resolve("network-tutorial.txt"); }
    static void load() {
        if (step >= 0) return;
        try { step = Files.exists(file()) ? Integer.parseInt(Files.readString(file()).trim()) : 0; } catch (Exception e) { step = 0; }
        stepAt = Util.getMillis();
    }
    static void advance(int from) {
        load();
        if (step != from) return;
        step++;
        stepAt = Util.getMillis();
        if (step >= STEPS.length) doneAt = stepAt;
        try { Files.writeString(file(), Integer.toString(step)); } catch (Exception ignored) { }
        if (step == 2) NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "NUEVO · DESBLOQUEADO", "MAPA|Apretá [M] para abrirlo. Los destinos ya están marcados."));
    }
    static void skip() { load(); step = STEPS.length - 1; advance(step); }

    /** Hooks from the rest of the client. */
    static void menuOpened(int section) {
        if (mc == null) mc = Minecraft.getInstance();
        advance(0);
        if (section == MenuScreen.MAPA) advance(1);
        if (section == MenuScreen.POZO) advance(2);
    }
    static void dimension() {
        if (mc.level.dimension() == Plots.WORLD) { advance(3); plotAt = Util.getMillis(); if (!TutorialScreen.seen()) tutorialAt = Util.getMillis() + 2800; }
        if (mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) { advance(3); advance(4); if (!TutorialScreen.seen(1)) pozoTutorialAt = Util.getMillis() + 2800; }
    }

    /** Left card: tutorial step, or the lot under your feet once the tutorial is done. */
    static void card(long now) {
        load();
        float x = p(24), y = p(300), cw = p(380), pad = p(18), inner = cw - 2 * pad;
        String head, title, body, chip, action, foot, foot2;
        int accent = RED;
        float alpha;
        if (mc.level.dimension() == Plots.WORLD && NetworkMod.clientPlot.myLots() == 0 && !PlotHolo.visible) {
            Step s = NO_LOT;
            head = "PARCELAS · SIN CASA"; title = s.title(); body = s.body(); chip = s.chip(); action = s.action();
            foot = "BUSCÁ LA BANDERA AMARILLA"; foot2 = "";
            accent = Ui.YELLOW; alpha = Ui.easeOut((now - plotAt) / 400f);
        } else if (step < STEPS.length) {
            Step s = STEPS[step];
            head = "TUTORIAL · PASO " + (step + 1) + " DE " + STEPS.length;
            title = s.title(); body = s.body(); chip = s.chip(); action = s.action();
            foot = s.target() >= 0 ? "SEGUÍ EL MARCADOR" : "TOCÁ LA TECLA"; foot2 = "SALTAR: /tutorial saltar";
            alpha = Ui.easeOut((now - stepAt) / 400f);
        } else {
            NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
            if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE && !pi.host().isEmpty()) { head = "PARCELAS · VECINO"; title = "HACER LUGAR"; body = "Pagá 16 y la casa de " + pi.host() + " se muda entera a un lote libre: este pasa a ser tuyo."; chip = "N"; action = "PARCELAS → COMPRAR"; }
            else if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE) { boolean first = pi.myLots() == 0; head = "PARCELAS · EN VENTA"; title = "SE VENDE"; body = first ? "Tu primer lote: 5 diamantes. Acá construís tu casa y tus cosas quedan a salvo." : "Pegado a tu terreno: sumalo por 16 diamantes."; chip = "N"; action = "PARCELAS → COMPRAR"; }
            else if (pi.here() == NetworkMod.PlotInfo.HERE_FREE) { head = "PARCELAS · LOTE LIBRE"; title = "BALDÍO"; body = "Solo se compran lotes pegados a los tuyos."; chip = null; action = null; }
            else if (!pi.host().isEmpty()) { head = "PARCELAS · SOCIAL"; title = pi.host().toUpperCase(); body = "Invitados " + pi.guests() + " de " + pi.limit() + "."; chip = null; action = null; }
            else return;
            foot = null; foot2 = null; accent = Ui.YELLOW; alpha = 1;
        }
        boolean plotCard = mc.level.dimension() == Plots.WORLD && NetworkMod.clientPlot.myLots() == 0;
        if (plotCard && now - plotAt > 12000 || !plotCard && step < STEPS.length && now - stepAt > 12000) {   // after a while it shrinks to one quiet line
            String pill = (plotCard ? "PARCELAS" : "TUTORIAL " + (step + 1) + "/" + STEPS.length) + " · " + title + "   [" + chip + "] " + action;
            float pw = Math.min(cw, w(pill.replace("[", "").replace("]", ""), 18) + p(36));
            float ph = p(30);
            fill(x, y, pw, ph, a(INK, 0.72f));
            fill(x, y, p(4), ph, accent);
            rich(pill, x + p(14), y + p(6), 18, SOFT);
            return;
        }
        List<String> lines = wrap(body, 22, inner);
        float h = pad + p(18) + p(10) + p(36) + p(10) + lines.size() * p(25) + (chip != null ? p(10) + p(24) : 0) + (foot != null ? p(10) + p(28) : 0) + pad - p(6);
        float slide = (1 - alpha) * p(-16);
        x += slide;
        fill(x, y, cw, h, a(INK, 0.84f * alpha));
        frame(x, y, cw, h, 1, a(LINE, alpha));
        float cy = y + pad;
        t(head, x + pad, cy, 18, a(SOFT, alpha));
        if (!plotCard && step < STEPS.length) {   // progress squares
            float sx = x + cw - pad;
            for (int i = STEPS.length - 1; i >= 0; i--) {
                float sz = i <= step ? p(10) : p(8);
                sx -= sz;
                if (i < step) fill(sx, cy + p(3), sz, sz, a(TEXT, alpha));
                else if (i == step) fill(sx, cy + p(3), sz, sz, a(accent, alpha));
                else frame(sx, cy + p(4), sz, sz, 1, a(DIM, alpha));
                sx -= p(4);
            }
        }
        cy += p(18) + p(10);
        t(title, x + pad, cy, 40, a(TEXT, alpha));
        cy += p(36) + p(10);
        for (String l : lines) { t(l, x + pad, cy, 22, a(BODY, alpha)); cy += p(25); }
        if (chip != null) {
            cy += p(10);
            float cwid = rich("[" + chip + "]", x + pad, cy, 22, TEXT);
            t(action, x + pad + cwid + p(10), cy, 22, a(TEXT, alpha));
            cy += p(24);
        }
        if (foot != null) {
            cy += p(10);
            fill(x + pad, cy, inner, 1, a(LINE, alpha));
            cy += p(8);
            t(foot, x + pad, cy, 18, a(SOFT, alpha));
            t(foot2, x + cw - pad - w(foot2, 18), cy, 18, a(SOFT, alpha));
        }
    }

    // ------------------------------------------------------------------ world markers

    /** Projects a world point to screen; null if behind the camera. */
    static float[] project(Vec3 target) {
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 rel = target.subtract(cam.getPosition());
        double yaw = Math.toRadians(cam.getYRot()), pitch = Math.toRadians(cam.getXRot());
        Vec3 f = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 r = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 u = r.cross(f);
        double z = rel.dot(f);
        if (z < 0.5) return null;
        double tan = Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        float H = g.guiHeight(), W = g.guiWidth();
        return new float[]{(float) (W / 2 + rel.dot(r) / z / tan * H / 2), (float) (H / 2 - rel.dot(u) / z / tan * H / 2)};
    }

    /** Pulsing pin: label, square with a colored dot, a line fading down to the spot. */
    static void pin(String label, Vec3 at, int dot, float pulse) {
        float[] s = project(at);
        if (s == null) return;
        float lineH = p(40), sq = p(16);
        float bottom = s[1], sqY = bottom - lineH - p(6) - sq, labY = sqY - p(6) - p(26);
        int c = a(TEXT, pulse);
        for (int i = 0; i < lineH; i++) fill(s[0] - Math.max(1, p(1)), bottom - lineH + i, Math.max(1, p(2)), 1, a(TEXT, pulse * (1 - i / lineH)));
        frame(s[0] - sq / 2, sqY, sq, sq, Math.max(1, p(2)), c);
        fill(s[0] - p(2), sqY + sq / 2 - p(2), Math.max(1, p(4)), Math.max(1, p(4)), a(dot, pulse));
        float lw = w(label, 22) + p(20);
        fill(s[0] - lw / 2, labY, lw, p(26), a(INK, 0.8f * pulse));
        t(label, s[0] - lw / 2 + p(10), labY + p(3), 22, c);
    }

    static void markers(long now) {
        float pulse = 0.775f + 0.225f * (float) Math.cos(now / 2400.0 * Math.PI * 2);
        Vec3 me = mc.player.position();
        if (mc.level.dimension() == Lobby.WORLD) {
            int focus = step >= 0 && step < STEPS.length ? STEPS[step].target() : -1;
            for (int i = 0; i < 3; i++) {
                if (focus >= 0 && i != focus) continue;
                Vec3 at = new Vec3(Lobby.PORTALS[i][0] + 0.5, Lobby.FLOOR + 1, Lobby.PORTALS[i][1] + 0.5);
                pin(ClientEvents.PLACES[i][0] + " · " + Math.round(at.distanceTo(me)) + " M", at, 0xFF000000 | CityPlan.RGB[i], pulse);
            }
        } else if (WorldMap.usable(mc)) {
            if (mc.level.dimension() == Plots.WORLD) {
                String csv = NetworkMod.clientLots;
                int hi = csv.lastIndexOf('H');
                if (hi >= 0 && hi + 1 < csv.length()) {
                    String[] v = csv.substring(hi + 1).split(",");
                    Vec3 at = new Vec3(Plots.lotX(Integer.parseInt(v[0])) + Plots.LOT / 2.0, Plots.GROUND + 1, Plots.lotZ(Integer.parseInt(v[1])) + Plots.LOT / 2.0);
                    if (at.distanceTo(me) > 6) pin("TU CASA · " + Math.round(at.distanceTo(me)) + " M", at, 0xFFFFD23F, pulse);
                }
            }
            for (WorldMap.Mark m : WorldMap.marksHere()) {
            Vec3 at = new Vec3(m.x() + 0.5, mc.player.getY(), m.z() + 0.5);
            pin(m.name() + " · " + Math.round(at.distanceTo(me)) + " M", at, m.color(), pulse);
            }
            String dim = mc.level.dimension().location().toString();
            for (MapData.El e : MapData.near(dim, me.x, me.z, 700, 6)) if (e.type.equals("mark")) imagePin(e, me, pulse);   // images stay on the map only
            if (MapScreen.ping != null && now - MapScreen.pingAt < 60000 && dim.equals(NetClient.s(MapScreen.ping, "dim", ""))) {   // a friend who sent where they are
                MapData.Track tr = MapData.TRACKS.get(NetClient.s(MapScreen.ping, "uuid", ""));
                double px = NetClient.d(MapScreen.ping, "x", 0), pz = NetClient.d(MapScreen.ping, "z", 0);
                if (tr != null && dim.equals(tr.dim)) { double[] p = tr.pos(now); px = p[0]; pz = p[1]; }
                Vec3 at = new Vec3(px, NetClient.d(MapScreen.ping, "y", me.y), pz);
                pin(NetClient.s(MapScreen.ping, "name", "?").toUpperCase() + " · " + Math.round(at.distanceTo(me)) + " M", at, CYAN, pulse);
            }
            if (dim.equals("minecraft:overworld")) {   // the closest terminal that is on, with how long it stays on
                com.google.gson.JsonObject best = null;
                double bd = 1e9;
                for (var e : NetClient.near) {
                    var o = e.getAsJsonObject();
                    if (!NetClient.b(o, "on")) continue;
                    double d = Math.hypot(NetClient.d(o, "x", 0) + 0.5 - me.x, NetClient.d(o, "z", 0) + 0.5 - me.z);
                    if (d < bd) { bd = d; best = o; }
                }
                if (best != null && bd > 3) {
                    int left = Math.max(0, NetClient.i(best, "left", 0) - (int) ((now - NetClient.nearAt) / 1000));
                    pin("TERMINAL PRENDIDA · " + Math.round(bd) + " M · " + Computers.mmss(left), new Vec3(NetClient.d(best, "x", 0) + 0.5, me.y, NetClient.d(best, "z", 0) + 0.5), Ui.RED, pulse);
                }
            }
        }
    }

    /** Your map images show up in the world: a thumbnail (animated if it's a GIF) over a line to the spot. */
    static void imagePin(MapData.El e, Vec3 me, float pulse) {
        Vec3 at = new Vec3(e.x, me.y, e.z);
        if (e.type.equals("mark")) { pin(e.name + " · " + Math.round(at.distanceTo(me)) + " M", at, e.color, pulse); return; }
        float[] s = project(at);
        if (s == null) return;
        float size = Math.max(14, p(46)), lineH = p(30);
        float top = s[1] - lineH - size;
        for (int i = 0; i < lineH; i++) fill(s[0] - Math.max(1, p(1)), s[1] - lineH + i, Math.max(1, p(2)), 1, a(TEXT, pulse * (1 - i / lineH)));
        int c = e.layer.equals("clan") ? Ui.YELLOW : TEXT;
        fill(s[0] - size / 2 - 2, top - 2, size + 4, size + 4, a(c, pulse));
        g.pose().pushPose();
        g.pose().translate(s[0] - size / 2, top, 0);
        float asp = Images.aspect(e.media);
        float iw = asp >= 1 ? size : size * asp, ih = asp >= 1 ? size / asp : size;
        g.pose().translate((size - iw) / 2, (size - ih) / 2, 0);
        Images.draw(g, e.media, iw, ih, e.hue, e.sat, e.con, 1);
        g.pose().popPose();
        String lbl = Math.round(at.distanceTo(me)) + " M";
        t(lbl, s[0] - w(lbl, 18) / 2, top - p(22), 18, a(c, pulse));
    }

    // ------------------------------------------------------------------ right column

    static double shownHand;

    /** Items carried that are still at risk (picked up in the pozo and not secured). */
    static int riskCache;
    static long riskAt;

    static int risk() {
        long now = Util.getMillis();
        if (now - riskAt < 250) return riskCache;
        riskAt = now;
        int n = 0;
        var p = Minecraft.getInstance().player;
        if (p == null) return riskCache = 0;
        var inv = p.getInventory();
        for (var list : java.util.List.of(inv.items, inv.armor, inv.offhand)) for (ItemStack s : list) {
            var cd = s.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (cd != null && cd.copyTag().contains(Loot.RISK)) n += s.getCount();
        }
        return riskCache = n;
    }

    /** Right column: diamonds, what's at risk, your house and clan. Returns its bottom edge. */
    static float stats() {
        float pw = p(268), x = g.guiWidth() - p(24) - pw, y = p(24), pad = p(14);
        int hand = mc.player.getInventory().countItem(Items.DIAMOND);
        shownHand += (hand - shownHand) * 0.2;
        int risk = risk();
        boolean live = NetworkMod.clientLive;
        float h = p(12) + 3 * (p(34) + p(8)) + p(8) + p(22) + p(5) + p(4) + (live ? p(8) + p(20) : 0) + p(12);
        fill(x, y, pw, h, a(INK, 0.78f));
        frame(x, y, pw, h, 1, LINE);
        float cy = y + p(12);
        item(Items.DIAMOND, x + pad, cy + p(4), p(26));
        String n1 = Long.toString(Math.round(shownHand));
        t(n1, x + pad + p(32), cy, 34, CYAN);
        t("EN MANO", x + pad + p(32) + w(n1, 34) + p(10), cy + p(12), 18, SOFT);
        cy += p(34) + p(8);
        boolean pozo = mc.level.dimension() != Lobby.WORLD && mc.level.dimension() != Plots.WORLD;
        int rc = risk > 0 ? (pozo ? RED : Ui.YELLOW) : DIM;
        frame(x + pad + p(3), cy + p(6), p(20), p(20), Math.max(1, p(2)), rc);
        if (risk > 0) fill(x + pad + p(9), cy + p(12), p(8), p(8), rc);
        String n3 = Integer.toString(risk);
        t(n3, x + pad + p(32), cy, 34, rc);
        t(risk > 0 ? (pozo ? "EN RIESGO" : "SIN ASEGURAR") : "TODO A SALVO", x + pad + p(32) + w(n3, 34) + p(10), cy + p(12), 18, SOFT);
        cy += p(34) + p(8);
        plotIcon(x + pad, cy + p(6), p(22), Ui.YELLOW);
        int lvl = NetClient.i(NetClient.me, "level", 0);
        String n2 = Integer.toString(NetworkMod.clientPlot.myLots());
        t(n2, x + pad + p(32), cy, 34, Ui.YELLOW);
        t((NetworkMod.clientPlot.myLots() == 1 ? "LOTE" : "LOTES") + " · CASA NV " + lvl, x + pad + p(32) + w(n2, 34) + p(10), cy + p(12), 18, SOFT);
        cy += p(34) + p(8);
        fill(x + pad, cy, pw - 2 * pad, 1, LINE);
        cy += p(8);
        com.google.gson.JsonObject clan = NetClient.obj(NetClient.social, "clan");
        String cn = clan == null ? "SIN CLAN" : NetClient.s(clan, "name", "CLAN");
        int cc = clan == null ? TEXT : 0xFF000000 | NetClient.i(clan, "color", 0xF4F4F2);
        t(cn, x + pad, cy, 20, cc);
        String exp = "EXP " + NetClient.i(NetClient.me, "exp", 0);
        t(exp, x + pw - pad - w(exp, 20), cy, 20, SOFT);
        cy += p(22) + p(5);
        fill(x + pad, cy, pw - 2 * pad, Math.max(1, p(4)), LINE);
        if (clan != null) fill(x + pad, cy, (pw - 2 * pad) * Math.min(1, NetClient.arr(clan, "members").size() / 10f), Math.max(1, p(4)), cc);
        cy += p(4);
        if (live) {
            cy += p(8);
            String b = "■ RODSQUARE EN VIVO";
            fill(x + pad, cy, w(b, 18) + p(16), p(20), GREEN);
            t(b, x + pad + p(8), cy + p(2), 18, INK);
        }
        return y + h;
    }

    // ------------------------------------------------------------------ toast

    static long toastAt;
    static void toast(long now, float top) {
        NetworkMod.Toast tt = NetworkMod.toasts.peek();
        if (tt == null) return;
        if (toastAt == 0) toastAt = now;
        long age = now - toastAt, life = 5200;
        if (age > life) { NetworkMod.toasts.poll(); toastAt = 0; return; }
        float f = age < 400 ? Ui.easeOut(age / 400f) : age > life - 500 ? 1 - Ui.easeOut((age - (life - 500)) / 500f) : 1;
        String head = tt.title(), big = null, body = tt.body();
        int bar = body.indexOf('|');
        if (bar >= 0) { big = body.substring(0, bar); body = body.substring(bar + 1); }
        float tw = p(340), x = g.guiWidth() - p(24) - tw + (1 - f) * p(24), y = top, pad = p(14);
        List<String> lines = wrap(body, 20, tw - p(6) - 2 * pad);
        float h = p(10) + p(18) + p(4) + (big != null ? p(30) + p(4) : 0) + lines.size() * p(23) + p(10);
        fill(x, y, tw, h, a(PANEL, f));
        fill(x + p(6), y, tw - p(6), 1, a(LINE, f)); fill(x + p(6), y + h - 1, tw - p(6), 1, a(LINE, f)); fill(x + tw - 1, y, 1, h, a(LINE, f));
        fill(x, y, p(6), h, a(0xFF000000 | tt.accent(), f));
        float cy = y + p(10), tx = x + p(6) + pad;
        t(head, tx, cy, 18, a(SOFT, f));
        cy += p(18) + p(4);
        if (big != null) { t(big, tx, cy, 30, a(TEXT, f)); cy += p(30) + p(4); }
        for (String l : lines) { rich(l, tx, cy, 20, a(BODY, f)); cy += p(23); }
    }

    // ------------------------------------------------------------------ crosshair + hotbar

    static void crosshair() {
        float cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f, s = Math.max(9, p(20)), th = Math.max(1, p(2));
        fill(cx - th / 2, cy - s / 2, th, s, a(TEXT, 0.9f));
        fill(cx - s / 2, cy - th / 2, s, th, a(TEXT, 0.9f));
    }

    static void hotbar() {
        // same footprint as vanilla (22 high at the bottom) so hearts, food and XP sit right above it
        float s = 20, gap = 2, total = 9 * s + 8 * gap;
        float x = g.guiWidth() / 2f - total / 2, y = g.guiHeight() - 21;
        int sel = mc.player.getInventory().selected;
        for (int i = 0; i < 9; i++) {
            float sx = x + i * (s + gap);
            fill(sx, y, s, s, a(INK, 0.45f));
            if (i == sel) frame(sx, y, s, s, 2, TEXT); else frame(sx, y, s, s, 1, a(TEXT, 0.35f));
            ItemStack st = mc.player.getInventory().getItem(i);
            if (!st.isEmpty()) {
                int ix = Math.round(sx + s / 2 - 8), iy = Math.round(y + s / 2 - 8);
                g.renderItem(st, ix, iy);
                g.renderItemDecorations(mc.font, st, ix, iy);
            }
        }
    }
}
