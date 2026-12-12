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
 * k = screen width / 1600. 0.71 (idea 1, "ciudad de neón"): black panels with a red neon edge, Chakra Petch (a size-10
 * TTF drawn a little smaller than VT323 was, F), green only for what is live.
 */
public final class NHud {
    static final int INK = 0xFF070707, PANEL = 0xFF141414, LINE = 0xFF2E2E2E, TEXT = 0xFFF4F4F2, SOFT = 0xFFC9C9C4, BODY = 0xFFE4E4E0, DIM = 0xFF9A9A96,
        CYAN = 0xFF00E5FF, GREEN = 0xFF53FC18;
    static int RED = Settings.accent;   // (yours: it follows the colour you pick for the notebook)
    static float k = 1;
    static Minecraft mc;
    static GuiGraphics g;

    static int p(float v) { return Math.round(v * k); }
    static int a(int c, float f) { return Ui.alpha(c, f); }
    static final float F = 0.84f;
    static Component vt(String s) { return ClientEvents.hud(s); }
    static float w(String s, float px) { return mc.font.width(vt(s)) * px * k / 10f * F; }

    /** Text with its top-left at (x, y) in screen units. */
    static void t(String s, float x, float y, float px, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        float sc = px * k / 10f * F;
        g.pose().scale(sc, sc, 1);
        g.drawString(mc.font, vt(s), 0, 0, color, false);
        g.pose().popPose();
    }

    static void fill(float x, float y, float w, float h, int c) { g.fill(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h), c); }
    /** A neon edge: the line, and a soft light round it. */
    static void glow(float x, float y, float w, float h, int c, float al) {
        float o = Math.max(1, p(2));
        for (int i = 3; i >= 1; i--) frame(x - o * i, y - o * i, w + 2 * o * i, h + 2 * o * i, o, a(c, al * 0.06f * (4 - i)));
        frame(x, y, w, h, Math.max(1, p(1.2f)), a(c, al * 0.95f));
    }
    /** A HUD panel: black, a red neon edge. */
    static void panel(float x, float y, float w, float h, float al) { fill(x, y, w, h, a(INK, 0.82f * al)); glow(x, y, w, h, RED, al); }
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
        float cx = x, al = (color >>> 24) / 255f;
        for (String part : s.split("(?=\\[)|(?<=\\])")) {
            if (part.startsWith("[") && part.endsWith("]")) {
                String key = part.substring(1, part.length() - 1);
                float kw = w(key, px) + p(10);
                fill(cx, y - p(1), kw, px * k * 1.05f, a(TEXT, al));   // the chip fades with its text
                t(key, cx + p(5), y, px, a(INK, al));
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

    static float avYaw = 30;
    static long avAt;
    /** You, bottom right, like in the inventory: in profile while you walk, turning slowly while you stand. */
    static void avatar() {
        int bw = Math.max(48, p(150)), bh = Math.max(72, p(230));
        int x1 = g.guiWidth() - p(24), y1 = g.guiHeight() - p(24), x0 = x1 - bw, y0 = y1 - bh;
        RoomScreen.halo(g, x0 + bw / 2f, y0 + bh * 0.45f, bw * 0.6f, RoomScreen.dark() ? 0x50FFFFFF : 0x38FFFFFF, 1);   // in the dark, a soft light behind you
        var pl = mc.player;
        long now = Util.getMillis();
        double sp = Math.hypot(pl.getX() - pl.xo, pl.getZ() - pl.zo);
        float target = sp > 0.03 ? (pl.isSprinting() ? 75 : 90) : 30 + 70 * (float) Math.sin(now / 2800.0);   // walking: in profile (the legs and the backpack show); still: turning slowly, front to back
        float dt = avAt == 0 ? 0 : Math.min(0.1f, (now - avAt) / 1000f);
        avAt = now;
        avYaw = (now / 25f) % 360;   // (0.72.1: always turning round, walking or not: the backpack shows every few seconds)
        float yb = pl.yBodyRot, yr = pl.getYRot(), xr = pl.getXRot(), yh = pl.yHeadRot, yho = pl.yHeadRotO;
        pl.yBodyRot = 180; pl.setYRot(180); pl.setXRot(sp > 0.03 ? 0 : 5 * (float) Math.sin(now / 1900.0)); pl.yHeadRot = 180; pl.yHeadRotO = 180;
        g.enableScissor(x0 - p(20), y0, x1 + p(20), y1 - p(26));
        try {
            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, x0 + bw / 2f, (y0 + y1 - p(26)) / 2f, Math.max(24, p(90)),
                new org.joml.Vector3f(0, pl.getBbHeight() / 2f + 0.0625f * pl.getScale(), 0), new org.joml.Quaternionf().rotateZ((float) Math.PI).rotateY((float) Math.toRadians(avYaw)), null, pl);
        } finally {
            g.disableScissor();
            pl.yBodyRot = yb; pl.setYRot(yr); pl.setXRot(xr); pl.yHeadRot = yh; pl.yHeadRotO = yho;
        }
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
        if (mc.screen == null) markers(now);   // not over the inventory or any other screen
        // with the notebook up the map is on its INICIO: the HUD's slides out to the left, and back when it shuts
        boolean away = mc.screen instanceof DeckScreen d && d.mode() != DeckScreen.FLAT && !(d instanceof MapScreen);
        long nowMs = Util.getMillis();
        slide += ((away ? 1 : 0) - slide) * Math.min(1, (nowMs - slideAt) / 140f);
        slideAt = nowMs;
        if (slide < 0.995f) {
            g.pose().pushPose();
            g.pose().translate(-Ui.smooth(slide) * p(260), 0, 0);
            minimap();
            g.pose().popPose();
        }
        g.setColor(1, 1, 1, 1 - Ui.smooth(slide));   // the rest fades with it
        card(now);
        float bottom = stats();
        toast(now, bottom + p(12));
        g.pose().pushPose();
        g.pose().translate(FirstPerson.hudX(), FirstPerson.hudY() - LIFT + Ui.smooth(slide) * 90, 0);
        hotbar();
        g.pose().popPose();
        if (slide < 0.5f) avatar();
        g.setColor(1, 1, 1, 1);
        friends(now);
        PlotHolo.hud(g, mc, now);
        if (tutorialAt > 0 && now > tutorialAt && mc.screen == null && ClientEvents.appear(now) >= 1) { tutorialAt = 0; mc.setScreen(new TutorialScreen()); }
        if (pozoTutorialAt > 0 && now > pozoTutorialAt && mc.screen == null && ClientEvents.appear(now) >= 1) { pozoTutorialAt = 0; mc.setScreen(new TutorialScreen(1)); }
    }

    static long tutorialAt, pozoTutorialAt;

    static void claimed(int house) {
        if (mc == null) mc = Minecraft.getInstance();
        NetworkMod.toasts.add(new NetworkMod.Toast(0xFFD23F, "LA CIUDAD · TU CASA", "ES TUYA|Construí adentro del cuadrado. Lo que traés del pozo lo GUARDÁS acá: MANTENÉ [E] en el menú que flota."));
    }

    /** In the pozo, near a terminal you haven't found: signal bars that fill as you get closer. */
    static void signal(long now) {
        if (now - NetClient.signalAt > 2500 || NetClient.signal <= 0) return;
        float x = p(24), y = p(24) + Math.max(72, p(220)) + p(40), s = NetClient.signal;
        fill(x, y, p(200), p(30), a(INK, 0.82f));
        fill(x, y, p(4), p(30), RED);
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
            String where = t.dim.contains("overworld") ? "POZO" : t.dim.contains("ciudad") ? "CIUDAD" : t.dim.contains("lobby") ? "SU HABITACIÓN" : "";
            String lbl = t.name.toUpperCase() + (where.isEmpty() ? "" : " · " + where);
            float lw = w(lbl, 16) + p(10);
            fill(x - lw - p(4), yy + size / 2f - p(10), lw, p(20), a(INK, 0.7f));
            t(lbl, x - lw + p(1), yy + size / 2f - p(8), 16, SOFT);
            n++;
        }
    }

    /** Top-left: map with a north tab, then route, coordinates and the two keys nobody should forget. */
    /** How far above the bottom edge the bar, the hearts and the hunger sit. */
    static final int LIFT = 14;
    static float slide;
    static long slideAt;

    static void minimap() {
        float x = p(24), y = p(24), s = p(176);
        fill(x, y, s, s, PANEL);
        float in = p(2);
        if (WorldMap.usable(mc)) WorldMap.draw(g, Math.round(x + in), Math.round(y + in), Math.round(s - 2 * in), Math.round(s - 2 * in), mc.player.getX(), mc.player.getZ(), 1f, false);
        else roomMap(x + in, y + in, s - 2 * in);
        if (WorldMap.usable(mc) && mc.level.dimension() == Plots.WORLD && NetClient.me != null && NetClient.me.has("hi")) {   // your house, always: at the edge when it is off the map
            float half = s / 2 - in - p(7);
            float dx = (float) (Plots.lotX(NetClient.i(NetClient.me, "hi", 0)) + NetClient.i(NetClient.me, "mx", 0) + 4 - mc.player.getX()), dz = (float) (Plots.lotZ(NetClient.i(NetClient.me, "hj", 0)) + NetClient.i(NetClient.me, "mz", 0) + 4 - mc.player.getZ());
            float hx = x + s / 2 + Mth.clamp(dx, -half, half), hy = y + s / 2 + Mth.clamp(dz, -half, half);
            fill(hx - p(6), hy - p(6), p(12), p(12), INK);
            fill(hx - p(4), hy - p(1), p(8), p(5), Ui.YELLOW);
            fill(hx - p(2), hy - p(4), p(4), p(3), Ui.YELLOW);
        }
        glow(x, y, s, s, RED, 1);
        float nw = w("N", 20) + p(12);
        fill(x + s / 2 - nw / 2, y - p(12), nw, p(20), INK);
        t("N", x + s / 2 - w("N", 20) / 2, y - p(10), 20, RED);
        // info box
        String route = ClientEvents.route(mc).replace(" // ", " · ");
        String coords = "X " + mc.player.getBlockX() + "  Y " + mc.player.getBlockY() + "  Z " + mc.player.getBlockZ();
        float by = y + s + p(8), bw = Math.max(w(route, 20), Math.max(w(coords, 20), w("(N) TU PC   (M) MAPA", 26))) + p(24);
        fill(x, by, bw, p(4 + 22 * 2 + 6 + 30 + 6), a(INK, 0.82f));
        fill(x, by, Math.max(1, p(2)), p(4 + 22 * 2 + 6 + 30 + 6), RED);
        t(route, x + p(8), by + p(4), 20, TEXT);
        t(coords, x + p(8), by + p(26), 20, SOFT);
        float ky = by + p(52);
        float kw = rich("[N]", x + p(8), ky + p(2), 26, TEXT);
        t("TU PC", x + p(8) + kw + p(8), ky + p(2), 26, TEXT);
        float mx0 = x + p(8) + kw + p(8) + w("TU PC", 26) + p(18);
        chipMx = mx0 + p(28); chipMy = ky + p(10);
        float kw2 = rich("[M]", mx0, ky + p(4), 20, TEXT);
        t("MAPA", mx0 + kw2 + p(6), ky + p(4), 20, SOFT);
    }

    /** In your room: the room from above, the computer, the door, and you. */
    static void roomMap(float x, float y, float s) {
        fill(x, y, s, s, 0xFF0B0B0B);
        var rs = NetClient.roomState;
        float u = s / 15f, ox = x + 2 * u, oy = y + u;
        fill(ox, oy, 11 * u, 13 * u, 0xFF161616);
        frame(ox, oy, 11 * u, 13 * u, Math.max(1, u * 0.5f), 0xFF3A3A3A);
        fill(ox + 3 * u, oy + u, 5 * u, u, 0xFF3B2A1A);   // desk
        float pulse = 0.6f + 0.4f * (float) Math.sin(Util.getMillis() / 300.0);
        fill(ox + Rooms.PC_X * u, oy + Rooms.PC_Z * u, u, u, a(RED, pulse));   // the computer
        fill(ox + 5 * u, oy + 12 * u, u, u, 0xFF8A8A86);   // door
        int[][] fr = Rooms.FRAMES;
        int bought = NetClient.arr(rs, "frames").size();
        for (int i = 0; i < fr.length; i++) {
            int c = i < bought ? CYAN : 0xFF2E2E2E;
            if (fr[i][0] == 0) fill(ox, oy + fr[i][1] * u, Math.max(1, u * 0.5f), fr[i][3] * u, c);
            else if (fr[i][0] == 1) fill(ox + 10.5f * u, oy + fr[i][1] * u, Math.max(1, u * 0.5f), fr[i][3] * u, c);
            else fill(ox + fr[i][1] * u, oy + 12.5f * u, fr[i][3] * u, Math.max(1, u * 0.5f), c);
        }
        double px = mc.player.getX() - NetClient.i(rs, "x", 0), pz = mc.player.getZ() - NetClient.i(rs, "z", 0);
        float cx = ox + Mth.clamp((float) px, 0.5f, 10.5f) * u, cy = oy + Mth.clamp((float) pz, 0.5f, 12.5f) * u;
        double yaw = Math.toRadians(mc.player.getYRot());
        float fx = (float) -Math.sin(yaw), fz = (float) Math.cos(yaw);
        for (int i = 0; i <= 6; i++) for (int j = -i / 2; j <= i / 2; j++) {   // a little triangle pointing where you look
            float back = (3 - i * 0.5f) * u * 0.5f, side = j * u * 0.3f;
            fill(cx + fx * back - fz * side, cy + fz * back + fx * side, Math.max(1, u * 0.4f), Math.max(1, u * 0.4f), TEXT);
        }
        t("TU HABITACIÓN", x + p(6), y + s - p(22), 16, DIM);
    }

    // ------------------------------------------------------------------ tutorial

    record Step(String title, String body, String chip, String action, int target) {}
    /** target: 0 the room's computer, 1 the pozo, -1 none. Each step is done by a state, so it never gets stuck. */
    static final Step[] STEPS = {
        new Step("TU HABITACIÓN", "Acá empezás siempre. La PC te muestra cómo vas y te lleva a la ciudad.", "E", "Usá la PC", 0),
        new Step("LA CIUDAD", "Entrá a la ciudad: ahí están todos, las casas y el pozo.", "E", "PC → ENTRAR A LA CIUDAD", 0),
        new Step("EL MAPA", "En el mapa de la ciudad elegís dónde va tu casa.", "M", "Abrí el mapa", -1),
        new Step("EL POZO", "Los diamantes salen de EL POZO. Tirate al pozo del centro.", "CAMINÁ", "Seguí el marcador EL POZO", 1),
        new Step("VOLVER Y GUARDAR", "Volvé por una terminal prendida y guardá lo que trajiste en tu casa.", "M", "Buscá una terminal prendida", -1)};
    static final Step NO_LOT = new Step("ELEGÍ TU CASA", "Abrí el mapa y hacé doble click en un lote libre: ahí va tu casa. Cuesta " + Plots.HOME_PRICE + " diamantes.", "M", "Abrí el mapa", -1);
    static long plotAt;

    static int step = -1;
    static long stepAt, doneAt;

    static Path file() { return TutorialScreen.home().resolve("network-tutorial2.txt"); }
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
    }
    static void skip() { load(); step = STEPS.length - 1; advance(step); }
    static boolean pcOpened, mapOpened;

    /** Whether step i is already true right now. */
    static boolean done(int i) {
        var d = mc.level.dimension();
        boolean away = d != Lobby.WORLD, pozo = Loot.inPozo(mc.level);
        int exp = NetClient.i(NetClient.me, "exp", 0);
        return switch (i) {
            case 0 -> pcOpened || away;
            case 1 -> away;
            case 2 -> mapOpened || NetworkMod.clientPlot.myLots() > 0;
            case 3 -> pozo || exp > 0;
            default -> exp > 0;
        };
    }
    static void check() { load(); for (int guard = 0; guard < STEPS.length && step < STEPS.length && done(step); guard++) advance(step); }

    /** Hooks from the rest of the client. */
    static void menuOpened(int section) {
        if (mc == null) mc = Minecraft.getInstance();
        if (section == MenuScreen.MAPA) mapOpened = true;
    }
    static long pozoIn;
    static void dimension() {
        long now = Util.getMillis();
        if (mc.level.dimension() == Plots.WORLD) plotAt = now;
        if (mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) pozoIn = now;
    }

    /** Left card: tutorial step, or the lot under your feet once the tutorial is done. */
    static void card(long now) {
        check();
        if (step < STEPS.length) return;   // the tutorial is the spotlight now
        float x = p(24), y = p(300), cw = p(380), pad = p(18), inner = cw - 2 * pad;
        String head, title, body, chip, action, foot, foot2;
        int accent = RED;
        float alpha;
        if (mc.level.dimension() == Plots.WORLD && NetworkMod.clientPlot.myLots() == 0 && !PlotHolo.visible && step >= STEPS.length) {
            Step s = NO_LOT;
            head = "LA CIUDAD · SIN CASA"; title = s.title(); body = s.body(); chip = s.chip(); action = s.action();
            foot = "TU OBJETIVO: LA CASA MÁS GRANDE"; foot2 = "";
            accent = Ui.YELLOW; alpha = Ui.easeOut((now - plotAt) / 400f);
        } else if (step < STEPS.length) {
            Step s = STEPS[step];
            head = "TUTORIAL · PASO " + (step + 1) + " DE " + STEPS.length;
            title = s.title(); body = s.body(); chip = s.chip(); action = s.action();
            foot = s.target() >= 0 ? "SEGUÍ EL MARCADOR" : "TOCÁ LA TECLA"; foot2 = "SALTAR: /tutorial saltar";
            alpha = Ui.easeOut((now - stepAt) / 400f);
        } else {
            NetworkMod.PlotInfo pi = NetworkMod.clientPlot;
            if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE && !pi.host().isEmpty()) { head = "LA CIUDAD · VECINO"; title = "HACER LUGAR"; body = "Pagá " + Plots.LOT_PRICE + " y la casa de " + pi.host() + " se muda entera a un lote libre: este pasa a ser tuyo."; chip = "E"; action = "en el menú que flota"; }
            else if (pi.here() == NetworkMod.PlotInfo.HERE_BUYABLE) { boolean first = pi.myLots() == 0; head = "LA CIUDAD · EN VENTA"; title = "SE VENDE"; body = first ? "Tu casa: " + Plots.HOME_PRICE + " diamantes. Acá construís y guardás lo que traés del pozo." : "Sumalo por " + Plots.LOT_PRICE + " diamantes: pegado a tu casa o como terreno aparte."; chip = "M"; action = "mapa · doble click"; }
            else if (pi.here() == NetworkMod.PlotInfo.HERE_FREE) { head = "LA CIUDAD · LOTE LIBRE"; title = "BALDÍO"; body = "Solo se compran lotes pegados a los tuyos."; chip = null; action = null; }
            else if (!pi.host().isEmpty()) { head = "LA CIUDAD · DE OTRO"; title = pi.host().toUpperCase(); body = "Invitados " + pi.guests() + " de " + pi.limit() + "."; chip = null; action = null; }
            else return;
            foot = null; foot2 = null; accent = Ui.YELLOW; alpha = 1;
        }
        boolean plotCard = mc.level.dimension() == Plots.WORLD && NetworkMod.clientPlot.myLots() == 0 && step >= STEPS.length;
        if (plotCard && now - plotAt > 12000 || !plotCard && step < STEPS.length && now - stepAt > 12000) {   // after a while it shrinks to one quiet line
            String pill = (plotCard ? "TU CASA" : "TUTORIAL " + (step + 1) + "/" + STEPS.length) + " · " + title + "   [" + chip + "] " + action;
            float pw = Math.min(cw, w(pill.replace("[", "").replace("]", ""), 18) + p(36));
            float ph = p(30);
            fill(x, y, pw, ph, a(INK, 0.82f));
            glow(x, y, pw, ph, accent, 0.8f);
            fill(x, y, p(4), ph, accent);
            rich(pill, x + p(14), y + p(6), 18, SOFT);
            return;
        }
        List<String> lines = wrap(body, 22, inner);
        float h = pad + p(18) + p(10) + p(36) + p(10) + lines.size() * p(25) + (chip != null ? p(10) + p(24) : 0) + (foot != null ? p(10) + p(28) : 0) + pad - p(6);
        float slide = (1 - alpha) * p(-16);
        x += slide;
        fill(x, y, cw, h, a(INK, 0.84f * alpha));
        glow(x, y, cw, h, accent, alpha);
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

    // ------------------------------------------------------------------ the tutorial: a spotlight and one line

    static int spotStep = -1;
    static long spotAt;
    static float chipMx, chipMy;   // where the [M] chip sits on the HUD

    /** Everything goes dark except the one thing to look at, with one line next to it; then it lets you play
     *  and only the brackets and the line stay until you do it. */
    static void spot(GuiGraphics gg, Minecraft m, long now) {
        g = gg; mc = m;
        k = Math.max(0.3f, g.guiWidth() / 1600f);
        check();
        if (mc.screen != null || ClientEvents.busy(now)) { spotStep = -1; return; }
        if (step > 2) return;   // only the first steps point at something; nobody is pushed to the pozo
        var d = mc.level.dimension();
        Vec3 me = mc.player.position(), world = null;
        float[] s = null;
        String line;
        float R = p(96);
        boolean hole = true;
        if (step <= 1) {
            var rs = NetClient.roomState;
            if (d != Lobby.WORLD || !rs.has("x")) return;
            world = new Vec3(NetClient.i(rs, "x", 0) + Rooms.PC_X + 0.5, NetClient.i(rs, "y", 0) + Rooms.PC_Y + 0.5, NetClient.i(rs, "z", 0) + Rooms.PC_Z + 0.5);
            line = step == 0 ? "TU PC" : "LA PC  →  SUBIR A LA CIUDAD";
            R = (float) Math.max(p(60), Math.min(p(220), g.guiHeight() * 0.9 / Math.max(1.5, world.distanceTo(me))));
        } else if (step == 2) {
            return;   // nothing points at the map any more: the tutorial opens by itself the first time you reach the city
        } else if (step == 3) {
            if (d != Plots.WORLD) return;
            world = new Vec3(CityPlan.CX + 0.5, CityPlan.G + 3, CityPlan.CZ + 0.5);
            double dist = Math.hypot(world.x - me.x, world.z - me.z);
            line = "ASCENSOR  ·  ENTRÁ Y USÁ LA PC  ·  " + Math.round(dist) + " M";
            R = (float) Math.max(p(40), Math.min(p(240), g.guiHeight() * 4.5 / Math.max(4, dist)));
        } else {
            if (d != net.minecraft.world.level.Level.OVERWORLD) return;
            line = "JUNTÁ DIAMANTES  ·  VOLVÉ POR UNA TERMINAL PRENDIDA";
            hole = false;
            if (now - spotAt > 9000 && spotStep == step) return;
        }
        if (spotStep != step) { spotStep = step; spotAt = now; mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value(), 0.6f, 0.5f)); }
        float W = g.guiWidth(), H = g.guiHeight(), age = (now - spotAt) / 1000f;
        boolean behind = false;
        if (world != null) { s = project(world); behind = s == null; }
        if (s == null || s[0] < 0 || s[0] > W || s[1] < 0 || s[1] > H) return;   // not in view (behind you): nothing on screen
        float dim = 0;   // the screen is never darkened
        float cx = s != null && hole ? s[0] : W / 2, cy = s != null && hole ? s[1] : H * 0.6f;
        if (s != null && hole) {
            float r = R + (1 - Ui.easeOut(age / 0.5f)) * p(60);
            if (dim > 0.01f) {
                int c = a(0xFF000000, dim);
                fill(0, 0, W, cy - r, c); fill(0, cy + r, W, H - cy - r, c); fill(0, cy - r, cx - r, 2 * r, c); fill(cx + r, cy - r, W - cx - r, 2 * r, c);
                for (int i = 0; i < 6; i++) { float in = i * p(4); frame(cx - r + in, cy - r + in, 2 * (r - in), 2 * (r - in), p(4), a(0xFF000000, dim * (1 - (i + 1) / 7f))); }
            }
            float pulse = 0.75f + 0.25f * (float) Math.sin(now / 300.0), L = p(22), th = Math.max(1, p(3));
            int c = a(TEXT, pulse);
            for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
                float bx = cx + sx * r, by = cy + sy * r;
                fill(sx < 0 ? bx : bx - L, sy < 0 ? by : by - th, L, th, c);
                fill(sx < 0 ? bx : bx - th, sy < 0 ? by : by - L, th, L, c);
            }
            cy = step <= 1 || cy + R + p(46) > H - p(40) ? cy - R - p(58) : cy + R + p(18);   // in the room the [E] prompt sits below: the line goes on top
        } else if (dim > 0.01f) fill(0, 0, W, H, a(0xFF000000, dim * 0.7f));
        float lw = w(line.replace("[", "").replace("]", ""), 26) + p(44), lx = Math.max(p(12), Math.min(W - lw - p(12), cx - lw / 2)), in = Ui.easeOut((age - 0.35f) / 0.4f);
        if (in <= 0) return;
        fill(lx, cy, lw, p(40), a(INK, 0.9f * in));
        glow(lx, cy, lw, p(40), RED, in);
        fill(lx, cy, p(4), p(40), a(RED, in));
        rich(line, lx + p(18), cy + p(8), 26, a(TEXT, in));
        for (int i = 0; i < STEPS.length; i++) fill(lx + p(18) + i * p(12), cy + p(40) + p(6), p(8), p(3), a(i < step ? TEXT : i == step ? RED : DIM, in));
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
        double tan = Math.tan(Math.toRadians(ClientEvents.Game.lastFov) / 2);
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
        glow(s[0] - sq / 2, sqY, sq, sq, RED, pulse);
        fill(s[0] - p(2), sqY + sq / 2 - p(2), Math.max(1, p(4)), Math.max(1, p(4)), a(dot, pulse));
        float lw = w(label, 22) + p(20);
        fill(s[0] - lw / 2, labY, lw, p(26), a(INK, 0.82f * pulse));
        frame(s[0] - lw / 2, labY, lw, p(26), Math.max(1, p(1)), a(RED, 0.85f * pulse));
        t(label, s[0] - lw / 2 + p(10), labY + p(4), 22, c);
    }

    static void markers(long now) {
        float pulse = 0.775f + 0.225f * (float) Math.cos(now / 2400.0 * Math.PI * 2);
        Vec3 me = mc.player.position();
        int focus = step >= 0 && step < STEPS.length ? STEPS[step].target() : -1;
        if (mc.level.dimension() == Lobby.WORLD) {
            var rs = NetClient.roomState;
            if (focus == 0 && rs.has("x")) {
                Vec3 at = new Vec3(NetClient.i(rs, "x", 0) + Rooms.PC_X + 0.5, NetClient.i(rs, "y", 0) + Rooms.PC_Y + 0.9, NetClient.i(rs, "z", 0) + Rooms.PC_Z + 0.5);
                if (at.distanceTo(me) > 2.2) pin("LA PC", at, RED, pulse);
            }
        } else if (WorldMap.usable(mc)) {
            if (mc.level.dimension() == Plots.WORLD) {
                String csv = NetworkMod.clientLots;
                int hi = csv.lastIndexOf('H');
                if (hi >= 0 && hi + 1 < csv.length()) {
                    String[] v = csv.substring(hi + 1).split(",");
                    double cx = v.length > 3 ? Integer.parseInt(v[2]) : Plots.LOT / 2.0, cz = v.length > 3 ? Integer.parseInt(v[3]) : Plots.LOT / 2.0;
                    Vec3 at = new Vec3(Plots.lotX(Integer.parseInt(v[0])) + cx, Plots.GROUND + 1, Plots.lotZ(Integer.parseInt(v[1])) + cz);
                    // close to home the floating menu is the guide: no pin on top of it
                    if (at.distanceTo(me) > 22 && !PlotHolo.visible && ClientEvents.appear(now) >= 1) pin("TU CASA · " + Math.round(at.distanceTo(me)) + " M", at, 0xFFFFD23F, pulse);
                }
                Vec3 pozo = new Vec3(CityPlan.CX + 0.5, CityPlan.G + 1, CityPlan.CZ + 0.5);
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
                if (best != null && bd > 3 && SHOW_TERMINAL) {   // (0.74.2: not shown in the world any more)
                    int left = Math.max(0, NetClient.i(best, "left", 0) - (int) ((now - NetClient.nearAt) / 1000));
                    pin("TERMINAL PRENDIDA · " + Math.round(bd) + " M · " + Computers.mmss(left), new Vec3(NetClient.d(best, "x", 0) + 0.5, me.y, NetClient.d(best, "z", 0) + 0.5), Ui.RED, pulse);
                }
            }
        }
    }

    static final boolean SHOW_TERMINAL = false;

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
    /** 0.73.5, to choose from: how the diamonds kept at home show next to the ones you carry. 0 beside, 1 a row of its own, 2 a strip under the panel, 3 small under the number. */
    static int diaStyle = 0;
    static float stats() {
        int carried = mc.player.getInventory().countItem(Items.DIAMOND), saved = NetClient.chestDia;   // (0.73.5: the big number is what you carry; the house's are told apart, and only if you have a house)
        shownHand += (carried - shownHand) * 0.2;
        int risk = risk();
        boolean live = NetworkMod.clientLive;
        boolean pozo = mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        int st = NetworkMod.clientPlot.myLots() > 0 || saved > 0 ? diaStyle : -1;
        float pw = p(268) + (st == 0 && live ? p(84) : 0), x = g.guiWidth() - p(24) - pw, y = p(24), pad = p(14);
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        if (st == 1) rows.add(new String[]{"DIAMANTES GUARDADOS", Integer.toString(saved)});
        if (pozo) {
            int depth = 63 - mc.player.getBlockY();
            long secs = (Util.getMillis() - pozoIn) / 1000;
            rows.add(new String[]{"PROFUNDIDAD", depth > 0 ? depth + " M" : "SUPERFICIE"}); rows.add(new String[]{"EN RIESGO", risk > 0 ? Integer.toString(risk) : "NADA"}); rows.add(new String[]{"TIEMPO EN EL POZO", String.format("%02d:%02d", secs / 60, secs % 60)});
        }
        float under = st == 3 ? p(16) : 0;
        float h = p(12) + p(34) + p(12) + under + (rows.isEmpty() ? 0 : p(8) + p(24) * (rows.size() + (pozo && risk > 0 ? 1 : 0)));
        panel(x, y, pw, h, 1);
        float cy = y + p(12);
        item(Items.DIAMOND, x + pad, cy + p(4), p(26));   // (still: asked)
        String n1 = Long.toString(Math.round(shownHand));
        t(n1, x + pad + p(32), cy + p(2), 34, TEXT);
        if (st == 0) {   // beside it: a thin rule, the number, and what it is in two short lines
            float hx = x + pad + p(32) + w(n1, 34) + p(14);
            String sv = Integer.toString(saved);
            fill(hx, cy + p(4), Math.max(1, p(1)), p(28), a(TEXT, 0.25f));
            t(sv, hx + p(12), cy + p(8), 24, SOFT);
            float cx2 = hx + p(12) + w(sv, 24) + p(8);
            t("DIAMANTES", cx2, cy + p(6), 13, a(TEXT, 0.55f)); t("GUARDADOS", cx2, cy + p(20), 13, a(TEXT, 0.55f));
        }
        if (st == 3) t(saved + " DIAMANTES GUARDADOS", x + pad + p(32), cy + p(36), 14, SOFT);
        if (live) {
            String b = "EN VIVO";
            float bw = w(b, 18) + p(26), bx = x + pw - pad - bw, byy = cy + p(6);
            fill(bx, byy, bw, p(20), a(INK, 0.9f));
            glow(bx, byy, bw, p(20), GREEN, 1);
            fill(bx + p(7), byy + p(7), p(6), p(6), a(GREEN, 0.6f + 0.4f * (float) Math.sin(Util.getMillis() / 260.0)));
            t(b, bx + p(18), byy + p(3), 18, GREEN);
        }
        if (!rows.isEmpty()) {
            cy += p(34) + p(12) + under;
            fill(x + pad, cy, pw - 2 * pad, 1, a(TEXT, 0.14f));
            cy += p(8);
            for (String[] r : rows) {
                t(r[0], x + pad, cy + p(3), 16, SOFT);
                t(r[1], x + pw - pad - w(r[1], 18), cy + p(2), 18, r[0].equals("EN RIESGO") && risk > 0 ? RED : TEXT);
                cy += p(24);
                if (r[0].equals("EN RIESGO") && risk > 0) { t("SE GUARDA AL VOLVER A TU CASA", x + pad, cy + p(3), 15, a(RED, 0.85f)); cy += p(24); }
            }
        }
        if (st == 2) {   // a strip of its own, hanging under the panel
            float sy = y + h + p(4);
            String sv = Integer.toString(saved);
            fill(x, sy, pw, p(24), a(INK, 0.82f));
            frame(x, sy, pw, p(24), 1, a(TEXT, 0.18f));
            t("DIAMANTES GUARDADOS", x + pad, sy + p(5), 15, SOFT);
            t(sv, x + pw - pad - w(sv, 17), sy + p(4), 17, TEXT);
            return sy + p(24);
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
        fill(x, y, tw, h, a(INK, 0.86f * f));
        glow(x, y, tw, h, 0xFF000000 | tt.accent(), f * 0.7f);
        fill(x, y, p(6), h, a(0xFF000000 | tt.accent(), f));
        float cy = y + p(10), tx = x + p(6) + pad;
        t(head, tx, cy, 18, a(SOFT, f));
        cy += p(18) + p(4);
        if (big != null) { t(big, tx, cy, 30, a(TEXT, f)); cy += p(30) + p(4); }
        for (String l : lines) { rich(l, tx, cy, 20, a(BODY, f)); cy += p(23); }
    }

    // ------------------------------------------------------------------ crosshair + hotbar

    static void crosshair() {
        if (mc.screen != null) return;   // not over the inventory in the air, nor any other screen
        float cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f, s = Math.max(7, p(18)), th = Math.max(1, p(2));
        frame(Math.round(cx - s / 2), Math.round(cy - s / 2), Math.round(s), Math.round(s), 1, a(RED, 0.9f));
        fill(Math.round(cx) - 1, Math.round(cy) - 1, 2, 2, a(TEXT, 0.95f));
        float cd = mc.player.getAttackStrengthScale(0);   // (the vanilla crosshair, which we replace, was what showed it)
        if (cd < 1) { float bw = Math.max(16, p(34)); fill(cx - bw / 2, cy + s / 2 + p(8), bw, th + 1, a(INK, 0.6f)); fill(cx - bw / 2, cy + s / 2 + p(8), bw * cd, th + 1, a(RED, 0.9f)); }
    }

    static void hotbar() {
        // same footprint as vanilla (22 high at the bottom) so hearts, food and XP sit right above it
        float s = 20, gap = 2, total = 9 * s + 8 * gap;
        float x = g.guiWidth() / 2f - total / 2, y = g.guiHeight() - 21;
        int sel = mc.player.getInventory().selected;
        for (int i = 0; i < 9; i++) {
            float sx = x + i * (s + gap);
            fill(sx, y, s, s, a(INK, 0.45f));
            if (i == sel) glow(sx, y, s, s, RED, 1); else frame(sx, y, s, s, 1, a(TEXT, 0.28f));
            ItemStack st = mc.player.getInventory().getItem(i);
            int tn = StickerScreen.tint(st);
            if (tn != 0) fill(sx + 2, y + 2, s - 4, s - 4, tn);
            if (!st.isEmpty()) {
                int ix = Math.round(sx + s / 2 - 8), iy = Math.round(y + s / 2 - 8);
                g.renderItem(st, ix, iy);
                g.renderItemDecorations(mc.font, st, ix, iy);
            }
        }
    }
}
