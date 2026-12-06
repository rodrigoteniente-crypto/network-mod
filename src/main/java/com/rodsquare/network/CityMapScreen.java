package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;

import static com.rodsquare.network.Ui.*;

/**
 * The map of the city (M in the city or in your room): every parcel and who has it, drawn as a plan that builds
 * itself when it opens. The point of the game is on it: the biggest house wears a star, yours glows, and the chart
 * on the side shows yours against everybody else's. Double click a free lot to buy it, right where the square
 * should go; double click your house to make it bigger.
 */
public class CityMapScreen extends Screen {
    static double camX = CityPlan.CX, camZ = CityPlan.CZ + 20;
    boolean centred;
    static float zoom = 1.7f;
    static boolean forClan;

    final long openedAt = Util.getMillis();
    float k = 1;
    double pressX, pressY;
    boolean pressed, dragging;
    long lastClickAt;
    long lastClickKey = Long.MIN_VALUE, hoverKey = Long.MIN_VALUE;
    String flash = "";
    long flashAt;
    int flashColor = YELLOW;
    long dataAt = -1, newHomeAt;
    boolean hadHome;

    record Home(int i, int j, String name, int lvl, int mx, int mz, int area, int lots, boolean me, boolean clan, boolean ours, int color) {}
    final List<Home> homes = new ArrayList<>();
    final Map<Long, Home> byLot = new HashMap<>();
    final Map<Long, String> extra = new HashMap<>();
    final Map<Long, Boolean> extraMine = new HashMap<>();
    Home mine, ours, biggest;

    CityMapScreen() { super(Component.literal("LA CIUDAD")); }

    static final int SIDE = 190;

    @Override
    protected void init() {
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / 600f, realH / 330f));
        width = Math.round(realW / k); height = Math.round(realH / k);
        NetClient.send("cityMap", null);
        NetClient.cityDirty = false;
        parse();
        int x = width - SIDE + 12, w = SIDE - 24;
        boolean inCity = minecraft.level.dimension() == Plots.WORLD;
        if (mine != null && inCity) addRenderableWidget(new NButton(x, height - 92, w, 18, ClientEvents.vt("IR A MI CASA"), b -> { NetClient.send("goHome", null); onClose(); }, false).accent(YELLOW));
        if (!NetClient.s(NetClient.cityMap, "clanName", "").isEmpty())
            addRenderableWidget(new NButton(x, height - 70, w, 18, ClientEvents.vt(forClan ? "COMPRO PARA MI CLAN: SÍ" : "COMPRO PARA MI CLAN: NO"), b -> { forClan = !forClan; rebuildWidgets(); }, forClan).accent(0xFF000000 | NetClient.i(NetClient.cityMap, "clanColor", 0xFFD23F)));
        if (inCity && !centred && Math.abs(minecraft.player.getZ() - Plots.OZ) < 700) { centred = true; camX = minecraft.player.getX(); camZ = minecraft.player.getZ(); }   // always opens on you
        addRenderableWidget(new NButton(x, height - 48, w / 2 - 2, 18, ClientEvents.vt("CÓMO ES"), b -> minecraft.setScreen(new TutorialScreen()), false));
        addRenderableWidget(new NButton(x + w / 2 + 2, height - 48, w / 2 - 2, 18, ClientEvents.vt("CERRAR [M]"), b -> onClose(), false));
        NHud.menuOpened(MenuScreen.MAPA);
        play(SoundEvents.BEACON_POWER_SELECT, 1.6f, 0.35f);
    }

    void play(net.minecraft.sounds.SoundEvent s, float pitch, float vol) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol)); }
    void play(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> s, float pitch, float vol) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s.value(), pitch, vol)); }

    /** Reads the server's map whenever a new one arrives. */
    void parse() {
        if (NetClient.cityMapAt == dataAt) return;
        dataAt = NetClient.cityMapAt;
        homes.clear(); byLot.clear(); extra.clear(); extraMine.clear(); mine = null; ours = null; biggest = null;
        for (var e : NetClient.arr(NetClient.cityMap, "homes")) {
            JsonObject o = e.getAsJsonObject();
            Home h = new Home(NetClient.i(o, "i", 0), NetClient.i(o, "j", 0), NetClient.s(o, "name", "?"), NetClient.i(o, "lvl", 0), NetClient.i(o, "mx", 4), NetClient.i(o, "mz", 4),
                NetClient.i(o, "area", 8), NetClient.i(o, "lots", 1), NetClient.b(o, "me"), NetClient.b(o, "clan"), NetClient.b(o, "ours"), NetClient.i(o, "color", 0));
            homes.add(h);
            byLot.put(Plots.key(h.i, h.j), h);
            if (h.me) mine = h;
            if (h.ours) ours = h;
            if (biggest == null || Houses.side(h.area, h.lots) > Houses.side(biggest.area, biggest.lots)) biggest = h;
        }
        for (var e : NetClient.arr(NetClient.cityMap, "extra")) {
            JsonObject o = e.getAsJsonObject();
            long key = Plots.key(NetClient.i(o, "i", 0), NetClient.i(o, "j", 0));
            extra.put(key, NetClient.s(o, "name", "?"));
            extraMine.put(key, NetClient.b(o, "me"));
        }
        if (mine != null && !hadHome && dataAt > 0 && Util.getMillis() - openedAt > 400) { newHomeAt = Util.getMillis(); play(SoundEvents.PLAYER_LEVELUP, 1.2f, 0.6f); }
        hadHome = mine != null;
    }

    // ------------------------------------------------------------------ geometry

    int mapW() { return width - SIDE; }
    float sx(double wx) { return (float) (mapW() / 2.0 + (wx - camX) * zoom); }
    float sy(double wz) { return (float) (height / 2.0 + (wz - camZ) * zoom); }
    double wx(double sx) { return camX + (sx - mapW() / 2.0) / zoom; }
    double wz(double sy) { return camZ + (sy - height / 2.0) / zoom; }

    /** Lot key under a screen point, or MIN_VALUE on a street / out of the city. */
    long lotAt(double mx, double my) {
        if (mx < 0 || mx >= mapW()) return Long.MIN_VALUE;
        int x = (int) Math.floor(wx(mx)), z = (int) Math.floor(wz(my));
        Integer i = Plots.lotIndex(x, Plots.OX), j = Plots.lotIndex(z, Plots.OZ);
        if (i == null || j == null) return Long.MIN_VALUE;
        int bi = Math.floorDiv(i, Plots.PER), bj = Math.floorDiv(j, Plots.PER), r = NetClient.i(NetClient.cityMap, "r", Plots.R);
        if (bi < -r || bi > r || bj < -r || bj > r) return Long.MIN_VALUE;
        return Plots.key(i, j);
    }

    boolean buyer() { return forClan ? ours == null : mine == null; }
    boolean touches(long key) {
        int i = Plots.ki(key), j = Plots.kj(key);
        for (long n : new long[]{Plots.key(i + 1, j), Plots.key(i - 1, j), Plots.key(i, j + 1), Plots.key(i, j - 1)}) {
            Home h = byLot.get(n);
            if (h != null && (forClan ? h.ours : h.me) || Boolean.TRUE.equals(extraMine.get(n))) return true;
        }
        return false;
    }

    /** What a double click on this lot would do, and why not. {verb, reason} — verb null when nothing. */
    String[] action(long key) {
        if (key == Long.MIN_VALUE) return new String[]{null, ""};
        if (Plots.central(key)) return new String[]{null, "EL CENTRO DE LA CIUDAD: NO SE VENDE"};
        Home h = byLot.get(key);
        if (h != null && (forClan ? h.ours : h.me)) {
            int next = forClan ? NetClient.i(NetClient.cityMap, "clanNext", 0) : NetClient.i(NetClient.cityMap, "next", 0);
            return next > 0 ? new String[]{"MEJORAR", "DOBLE CLICK: MEJORAR · " + next + " DIAMANTES"} : new String[]{null, "ESTÁ AL MÁXIMO"};
        }
        if (h != null || extra.containsKey(key)) return new String[]{null, "ES DE " + (h != null ? h.name : extra.get(key)).toUpperCase()};
        if (buyer()) {
            int price = NetClient.i(NetClient.cityMap, "price", Plots.HOME_PRICE), have = NetClient.i(NetClient.cityMap, "have", 0);
            if (have < price && !NetClient.b(NetClient.cityMap, "op")) return new String[]{null, "TU CASA CUESTA " + price + " DIAMANTES · TENÉS " + have + ", TE FALTAN " + (price - have)};
            return new String[]{"COMPRAR", "DOBLE CLICK: TU CASA ACÁ · " + price + " DIAMANTES"};
        }
        if (!touches(key)) return new String[]{null, "PARA SUMAR LOTES, TIENEN QUE TOCAR TU CASA"};
        int lots = NetClient.i(NetClient.cityMap, "lots", 1), max = NetClient.i(NetClient.cityMap, "maxLots", 1);
        if (!forClan && lots >= max && !NetClient.b(NetClient.cityMap, "op")) return new String[]{null, "MEJORÁ TU CASA A NIVEL " + (4 + lots) + " PARA SUMAR LOTES"};
        return new String[]{"SUMAR", "DOBLE CLICK: SUMAR ESTE LOTE · " + NetClient.i(NetClient.cityMap, "lotPrice", Plots.LOT_PRICE) + " DIAMANTES"};
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        parse();
        if (NetClient.cityDirty) { NetClient.cityDirty = false; NetClient.send("cityMap", null); }
        int mx = Math.round(rmx / k), my = Math.round(rmy / k);
        long now = Util.getMillis();
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        float in = easeOut((now - openedAt) / 350f);
        g.fill(0, 0, width, height, alpha(0xFA050505, in));
        g.enableScissor(0, 0, mapW(), height);   // the pose's scale is applied by the scissor itself
        map(g, mx, my, now);
        g.disableScissor();
        header(g, now);
        side(g, now);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    float reveal(long now, double wx, double wz) {
        double d = Math.hypot(wx - CityPlan.CX, wz - CityPlan.CZ);
        return easeOut((now - openedAt - 150 - (long) (d * 2.2)) / 420f);
    }

    void map(GuiGraphics g, int mx, int my, long now) {
        int r = NetClient.i(NetClient.cityMap, "r", Plots.R);
        // blueprint grid behind everything
        float grid = 16 * zoom;
        if (grid > 6) {
            double gx0 = Math.floor(wx(0) / 16) * 16, gz0 = Math.floor(wz(0) / 16) * 16;
            for (double gx = gx0; sx(gx) < mapW(); gx += 16) g.fill(Math.round(sx(gx)), 0, Math.round(sx(gx)) + 1, height, 0x0FFFFFFF);
            for (double gz = gz0; sy(gz) < height; gz += 16) g.fill(0, Math.round(sy(gz)), mapW(), Math.round(sy(gz)) + 1, 0x0FFFFFFF);
        }
        long hk = lotAt(mx, my);
        if (hk != hoverKey) { hoverKey = hk; if (hk != Long.MIN_VALUE && now - openedAt > 600) play(SoundEvents.NOTE_BLOCK_HAT, 1.9f, 0.12f); }
        for (int bi = -r; bi <= r; bi++) for (int bj = -r; bj <= r; bj++) {
            if (Plots.centralBlock(bi, bj)) continue;
            int bx = Plots.OX + bi * Plots.CELL, bz = Plots.OZ + bj * Plots.CELL;
            float rv = reveal(now, bx + 32, bz + 32);
            if (rv <= 0) continue;
            // streets around the block
            g.fill(Math.round(sx(bx - Plots.ROAD)), Math.round(sy(bz - Plots.ROAD)), Math.round(sx(bx + Plots.CELL)), Math.round(sy(bz + Plots.CELL)), alpha(0xFF111111, rv));
            for (int i = 0; i < Plots.PER; i++) for (int j = 0; j < Plots.PER; j++) lot(g, bi * Plots.PER + i, bj * Plots.PER + j, rv, now, mx, my);
        }
        center(g, now);
        // the biggest house wears a star
        if (biggest != null) {
            float x = sx(Plots.lotX(biggest.i) + biggest.mx + biggest.area / 2.0), y = sy(Plots.lotZ(biggest.j) + biggest.mz);
            float bob = (float) Math.sin(now / 300.0) * 2;
            String s = "★ LA MÁS GRANDE";
            g.fill(Math.round(x - width(s, 1f) / 2f - 4), Math.round(y - 22 + bob), Math.round(x + width(s, 1f) / 2f + 4), Math.round(y - 10 + bob), 0xE0070707);
            label(g, s, Math.round(x - width(s, 1f) / 2f), Math.round(y - 20 + bob), 1f, YELLOW);
        }
        // you, if you're in the city
        if (minecraft.level.dimension() == Plots.WORLD) {
            float x = sx(minecraft.player.getX()), y = sy(minecraft.player.getZ());
            float p = 0.5f + 0.5f * (float) Math.sin(now / 200.0);
            int rr = 3 + Math.round(p * 3);
            g.renderOutline(Math.round(x) - rr, Math.round(y) - rr, rr * 2 + 1, rr * 2 + 1, alpha(TEXT, 1 - p * 0.6f));
            g.fill(Math.round(x) - 2, Math.round(y) - 2, Math.round(x) + 3, Math.round(y) + 3, TEXT);
            label(g, "ESTÁS ACÁ", Math.round(x) + 6, Math.round(y) - 4, 0.75f, TEXT);
        }
        for (var el : NetClient.arr(NetClient.cityMap, "players")) {   // everyone else in the city
            var pl = el.getAsJsonArray();
            int ox = Math.round(sx(pl.get(1).getAsDouble())), oy = Math.round(sy(pl.get(2).getAsDouble()));
            if (ox < 0 || ox > mapW() || oy < 0 || oy > height) continue;
            g.fill(ox - 2, oy - 2, ox + 3, oy + 3, 0xFF000000);
            g.fill(ox - 1, oy - 1, ox + 2, oy + 2, CYAN);
            label(g, pl.get(0).getAsString(), ox + 5, oy - 4, 0.75f, CYAN);
        }
        // a slow scan line over the plan
        float scan = ((now - openedAt) % 5200) / 5200f;
        int sy = Math.round(scan * height);
        g.fillGradient(0, sy - 18, mapW(), sy, 0, 0x14F4F4F2);
        // hover: what a double click does
        String[] act = action(hk);
        if (hk != Long.MIN_VALUE && !act[1].isEmpty() && !dragging) {
            int tw = width(act[1], 1f) + 12, tx = Math.min(mapW() - tw - 4, mx + 12), ty = my + 14;
            g.fill(tx, ty, tx + tw, ty + 14, 0xF0070707);
            g.renderOutline(tx, ty, tw, 14, act[0] != null ? YELLOW : LINE);
            label(g, act[1], tx + 6, ty + 3, 1f, act[0] != null ? YELLOW : MUTED);
        }
        if (now - flashAt < 2200) {
            float f = 1 - Math.max(0, (now - flashAt - 1600) / 600f);
            int tw = width(flash, 1.6f) + 20, tx = mapW() / 2 - tw / 2, ty = height - 54;
            g.fill(tx, ty, tx + tw, ty + 22, alpha(0xF0070707, f));
            g.fill(tx, ty, tx + 3, ty + 22, alpha(flashColor, f));
            label(g, flash, tx + 12, ty + 5, 1.6f, alpha(flashColor, f));
        }
    }

    /** One lot: free (dark), someone's (their square in grey or their clan colour), yours (yellow, glowing). */
    void lot(GuiGraphics g, int i, int j, float rv, long now, int mx, int my) {
        long key = Plots.key(i, j);
        int lx = Plots.lotX(i), lz = Plots.lotZ(j);
        float pop = 0.6f + 0.4f * Ui.back(rv);
        float cx = sx(lx + 8), cy = sy(lz + 8), half = 8 * zoom * pop;
        int x0 = Math.round(cx - half + zoom * 0.5f), y0 = Math.round(cy - half + zoom * 0.5f), x1 = Math.round(cx + half - zoom * 0.5f), y1 = Math.round(cy + half - zoom * 0.5f);
        Home h = byLot.get(key);
        String ex = extra.get(key);
        boolean hot = key == hoverKey;
        String[] act = hot ? action(key) : null;
        if (h == null && ex == null) {   // free
            g.fill(x0, y0, x1, y1, alpha(hot && act[0] != null ? 0xFF1A1810 : 0xFF0B0B0B, rv));
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, alpha(hot && act[0] != null ? 0xFF6A5A20 : 0xFF222222, rv));
            if (hot && act[0] != null && act[0].equals("COMPRAR")) {   // the square follows the mouse: that's where it goes
                int[] q = spot(i, j, mx, my);
                float qx = sx(lx + q[0]), qz = sy(lz + q[1]), qs = 8 * zoom;
                float p = 0.5f + 0.5f * (float) Math.sin(now / 160.0);
                g.fill(Math.round(qx), Math.round(qz), Math.round(qx + qs), Math.round(qz + qs), alpha(YELLOW, 0.18f + 0.12f * p));
                dashed(g, qx, qz, qs, alpha(YELLOW, 0.9f), now);
                label(g, "8×8", Math.round(qx + 2), Math.round(qz + 2), 0.75f, YELLOW);
            } else if (hot && act[0] != null) g.fill(x0, y0, x1, y1, alpha(YELLOW, 0.12f));
            return;
        }
        if (h == null) {   // somebody's extra lot
            boolean me = Boolean.TRUE.equals(extraMine.get(key));
            g.fill(x0, y0, x1, y1, alpha(me ? 0xFF3A3010 : 0xFF262626, rv));
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, alpha(me ? YELLOW : 0xFF3A3A3A, rv));
            return;
        }
        boolean mineH = h.me || h.ours;
        int col = mineH ? YELLOW : h.clan && h.color != 0 ? 0xFF000000 | h.color : 0xFF8A8A86;
        g.fill(x0, y0, x1, y1, alpha(mineH ? 0xFF16140C : 0xFF151515, rv));
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, alpha(0xFF2A2A2A, rv));
        float grow = h.me && now - newHomeAt < 1200 ? Ui.back((now - newHomeAt) / 1200f) : 1;
        if (h.me && now - PlotHolo.growAt < 1400 && PlotHolo.growI == h.i && PlotHolo.growJ == h.j)
            grow = (PlotHolo.growFrom + (PlotHolo.growTo - PlotHolo.growFrom) * Ui.back((now - PlotHolo.growAt) / 1400f)) / h.area;
        float qs = h.area * zoom * pop * grow, qx = sx(lx + h.mx + h.area / 2.0) - qs / 2, qz = sy(lz + h.mz + h.area / 2.0) - qs / 2;
        float p = mineH ? 0.6f + 0.4f * (float) Math.sin(now / 260.0) : 1;
        g.fill(Math.round(qx), Math.round(qz), Math.round(qx + qs), Math.round(qz + qs), alpha(col, (mineH ? 0.35f : 0.28f) * rv));
        g.renderOutline(Math.round(qx), Math.round(qz), Math.max(1, Math.round(qs)), Math.max(1, Math.round(qs)), alpha(col, p * rv));
        if (hot) g.renderOutline(Math.round(qx) - 2, Math.round(qz) - 2, Math.round(qs) + 4, Math.round(qs) + 4, alpha(TEXT, 0.6f));
        if (mineH && h.me && now - newHomeAt < 1600) {   // a ring going out from a house you just bought
            float f = (now - newHomeAt) / 1600f;
            int rr = Math.round(qs / 2 + f * 60);
            g.renderOutline(Math.round(qx + qs / 2) - rr, Math.round(qz + qs / 2) - rr, rr * 2, rr * 2, alpha(YELLOW, 1 - f));
        }
        if (zoom >= 1.1f) {
            String n = (h.me ? "VOS" : h.name.toUpperCase()) + " · NV " + h.lvl;
            float sc = zoom >= 2.4f ? 1f : 0.75f;
            int tw = width(n, sc);
            int tx = Math.round(cx - tw / 2f), ty = Math.round(sy(lz + 16)) - Math.round(9 * sc) - 1;
            g.fill(tx - 2, ty - 1, tx + tw + 2, ty + Math.round(8 * sc) + 1, alpha(0xE0070707, rv));
            label(g, n, tx, ty, sc, alpha(mineH ? YELLOW : SOFT, rv));
        }
        if (zoom >= 2.2f && qs > 18) Houses.draw(g, qx + qs / 2 - 7, qz + qs / 2 - 9, 14, h.lvl, 0, rv * 0.9f, now);
    }

    /** Where the 8x8 square goes inside lot (i, j) for the mouse at (mx, my): its top-left corner in lot blocks. */
    int[] spot(int i, int j, double mx, double my) {
        int lx = (int) Math.floor(wx(mx)) - Plots.lotX(i), lz = (int) Math.floor(wz(my)) - Plots.lotZ(j);
        return new int[]{Math.max(0, Math.min(8, lx - 4)), Math.max(0, Math.min(8, lz - 4))};
    }

    static void dashed(GuiGraphics g, float x, float y, float s, int c, long now) {
        int n = Math.max(4, Math.round(s / 3)), off = (int) (now / 120 % 2);
        for (int k = 0; k < n; k++) {
            if ((k + off) % 2 == 1) continue;
            float a = k * s / n, b = (k + 1) * s / n;
            g.fill(Math.round(x + a), Math.round(y), Math.round(x + b), Math.round(y) + 1, c);
            g.fill(Math.round(x + a), Math.round(y + s) - 1, Math.round(x + b), Math.round(y + s), c);
            g.fill(Math.round(x), Math.round(y + a), Math.round(x) + 1, Math.round(y + b), c);
            g.fill(Math.round(x + s) - 1, Math.round(y + a), Math.round(x + s), Math.round(y + b), c);
        }
    }

    /** The centre: four dark blocks, the square with its four screens and the pozo breathing red. */
    void center(GuiGraphics g, long now) {
        float rv = reveal(now, CityPlan.CX, CityPlan.CZ);
        if (rv <= 0) return;
        int x0 = CityPlan.CX - 68, z0 = CityPlan.CZ - 68;
        g.fill(Math.round(sx(x0)), Math.round(sy(z0)), Math.round(sx(x0 + 136)), Math.round(sy(z0 + 136)), alpha(0xFF0A0A0A, rv));
        for (int[] m : CityPlan.MASSES) g.fill(Math.round(sx(CityPlan.CX + m[0])), Math.round(sy(CityPlan.CZ + m[1])), Math.round(sx(CityPlan.CX + m[2] + 1)), Math.round(sy(CityPlan.CZ + m[3] + 1)), alpha(0xFF1B1B1B, rv));
        float t = now / 1000f;
        int[][] screens = {{-24, -27, 48, 1}, {-24, 26, 48, 1}, {-27, -24, 1, 48}, {26, -24, 1, 48}};
        for (int s = 0; s < 4; s++) {
            int[] q = screens[s];
            int c = net.minecraft.util.Mth.hsvToRgb((t * 0.05f + s * 0.25f) % 1f, 0.75f, 1f);
            g.fill(Math.round(sx(CityPlan.CX + q[0])), Math.round(sy(CityPlan.CZ + q[1])), Math.round(sx(CityPlan.CX + q[0] + q[2])) + 1, Math.round(sy(CityPlan.CZ + q[1] + q[3])) + 1, alpha(0xFF000000 | c, rv * 0.9f));
        }
        float cx = sx(CityPlan.CX + 0.5), cz = sy(CityPlan.CZ + 0.5);
        for (int ring = 3; ring >= 0; ring--) {
            float f = ((now / 900f) + ring * 0.25f) % 1f, s = (4 + ring * 3 + f * 3) * zoom;
            g.renderOutline(Math.round(cx - s), Math.round(cz - s), Math.round(s * 2), Math.round(s * 2), alpha(RED, (1 - f) * 0.7f * rv));
        }
        g.fill(Math.round(cx - 3.5f * zoom), Math.round(cz - 3.5f * zoom), Math.round(cx + 3.5f * zoom), Math.round(cz + 3.5f * zoom), alpha(0xFF000000, rv));
        String s = "EL POZO";
        label(g, s, Math.round(cx - width(s, 1f) / 2f), Math.round(cz + 6 * zoom), 1f, alpha(RED, rv));
    }

    /** Title and the goal, typed out. */
    void header(GuiGraphics g, long now) {
        float a = easeOut((now - openedAt - 100) / 400f);
        g.fillGradient(0, 0, mapW(), 64, 0xF0050505, 0);
        label(g, "LA CIUDAD", 14, 10, 2.6f, alpha(TEXT, a));
        String goal = "EL OBJETIVO: TENER LA CASA MÁS GRANDE DE LA CIUDAD";
        int chars = (int) Math.max(0, Math.min(goal.length(), (now - openedAt - 500) / 22));
        label(g, goal.substring(0, chars), 14, 36, 1f, YELLOW);
        if (chars == goal.length() && (now / 400) % 2 == 0) g.fill(14 + width(goal, 1f) + 2, 36, 14 + width(goal, 1f) + 6, 44, YELLOW);
        body(g, "EL POZO da diamantes · los diamantes agrandan tu casa", 14, 48, alpha(MUTED, a));
    }

    /** Right column: your house, you against the city, how to use the map. */
    void side(GuiGraphics g, long now) {
        int x = width - SIDE, w = SIDE;
        float a = easeOut((now - openedAt - 250) / 400f);
        g.fill(x, 0, width, height, alpha(0xFF0C0C0C, a));
        g.fill(x, 0, x + 1, height, alpha(LINE, a));
        int px = x + 12, y = 12, pw = w - 24;
        JsonObject cm = NetClient.cityMap;
        Home h = forClan ? ours : mine;
        int lvl = h == null ? 0 : h.lvl;
        label(g, forClan ? "CASA DEL CLAN" : "TU CASA", px, y, 1f, alpha(MUTED, a));
        if (h != null) {
            Houses.draw(g, px, y + 12, 34, lvl, 0, a, now);
            if (lvl < 8) Houses.draw(g, px + pw - 34, y + 12, 34, lvl + 1, 2, a, now);
            label(g, "NIVEL " + lvl, px + 40, y + 14, 1.5f, alpha(YELLOW, a));
            body(g, h.area + "×" + h.area + (h.lots > 1 ? " + " + (h.lots - 1) + " lotes" : ""), px + 40, y + 32, alpha(SOFT, a));
            int next = forClan ? NetClient.i(cm, "clanNext", 0) : NetClient.i(cm, "next", 0);
            body(g, next > 0 ? "próximo: " + next + " DIAMANTES" : "nivel máximo", px + 40, y + 42, alpha(MUTED, a));
        } else {
            Houses.draw(g, px, y + 12, 34, 0, 1, a, now);
            label(g, "ELEGÍ DÓNDE", px + 40, y + 14, 1.5f, alpha(YELLOW, a));
            body(g, "doble click en un", px + 40, y + 32, alpha(SOFT, a));
            body(g, "lote libre · " + NetClient.i(cm, "price", Plots.HOME_PRICE) + " DIAMANTES", px + 40, y + 42, alpha(SOFT, a));
        }
        ClientEvents.icon(g, Items.DIAMOND, px, y + 56, 0.75f);
        body(g, NetClient.i(cm, "have", 0) + " en mano · " + NetClient.i(cm, "safe", 0) + " guardados", px + 14, y + 58, alpha(CYAN, a));
        y += 76;
        label(g, "VOS CONTRA LA CIUDAD", px, y, 1f, alpha(TEXT, a));
        List<Integer> sizes = new ArrayList<>();
        for (Home o : homes) sizes.add(o.area * 100 + o.lots);
        sizes.sort((p, q) -> Float.compare(Houses.side(q / 100, q % 100), Houses.side(p / 100, p % 100)));
        Houses.chart(g, px, y + 12, pw, 70, h == null ? 8 : h.area, h == null ? 1 : h.lots, h != null, sizes, a, easeOut((now - openedAt - 500) / 900f));
        y += 92;
        String[][] legend = {{"■", "TU CASA", "y"}, {"■", "DE OTRO JUGADOR", "g"}, {"□", "LOTE LIBRE", "d"}};
        for (int i = 0; i < legend.length; i++) {
            int c = legend[i][2].equals("y") ? YELLOW : legend[i][2].equals("g") ? 0xFF8A8A86 : 0xFF4A4A4A;
            label(g, legend[i][0], px, y + i * 11, 1f, alpha(c, a));
            body(g, legend[i][1], px + 12, y + i * 11, alpha(SOFT, a));
        }
        y += 38;
        body(g, "rueda: zoom · arrastrá: mover", px, y, alpha(MUTED, a));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double rx, double ry, int button) {
        double mx = rx / k, my = ry / k;
        if (super.mouseClicked(mx, my, button)) return true;
        if (mx >= mapW()) return false;
        pressed = true; dragging = false; pressX = mx; pressY = my;
        return true;
    }

    @Override
    public boolean mouseReleased(double rx, double ry, int button) {
        double mx = rx / k, my = ry / k;
        boolean wasDrag = dragging;
        pressed = false; dragging = false;
        if (super.mouseReleased(mx, my, button)) return true;
        if (wasDrag || mx >= mapW() || button != 0) return true;
        long key = lotAt(mx, my), now = Util.getMillis();
        if (key == lastClickKey && now - lastClickAt < 380) { act(key, mx, my); lastClickAt = 0; }
        else { lastClickKey = key; lastClickAt = now; if (key != Long.MIN_VALUE) play(SoundEvents.NOTE_BLOCK_BIT, 1.5f, 0.2f); }
        return true;
    }

    void act(long key, double mx, double my) {
        String[] a = action(key);
        if (a[0] == null) {
            if (key != Long.MIN_VALUE) { say(a[1].isEmpty() ? "NO SE PUEDE" : a[1], RED); play(SoundEvents.NOTE_BLOCK_BASS, 0.6f, 0.6f); }
            return;
        }
        int i = Plots.ki(key), j = Plots.kj(key);
        switch (a[0]) {
            case "MEJORAR" -> { NetClient.send("houseUp", Map.of("clan", forClan)); say("MEJORANDO…", YELLOW); }
            case "COMPRAR" -> {
                int[] q = spot(i, j, mx, my);
                NetClient.send("buyLot", Map.of("i", i, "j", j, "x", q[0] + 4, "z", q[1] + 4, "clan", forClan));
                say("COMPRANDO…", YELLOW);
            }
            default -> { NetClient.send("buyLot", Map.of("i", i, "j", j, "x", 8, "z", 8, "clan", forClan)); say("SUMANDO EL LOTE…", YELLOW); }
        }
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3f, 0.9f);
    }

    void say(String s, int color) { flash = s; flashAt = Util.getMillis(); flashColor = color; }

    @Override
    public boolean mouseDragged(double rx, double ry, int button, double dx, double dy) {
        double mx = rx / k, my = ry / k;
        if (super.mouseDragged(mx, my, button, dx / k, dy / k)) return true;
        if (!pressed) return false;
        if (!dragging && Math.hypot(mx - pressX, my - pressY) > 3) dragging = true;
        if (dragging) { camX -= dx / k / zoom; camZ -= dy / k / zoom; }
        return true;
    }

    @Override
    public boolean mouseScrolled(double rx, double ry, double sx, double sy) {
        double mx = rx / k, my = ry / k;
        if (mx >= mapW()) return super.mouseScrolled(mx, my, sx, sy);
        double wx0 = wx(mx), wz0 = wz(my);
        zoom = Math.max(0.5f, Math.min(5f, zoom * (sy > 0 ? 1.2f : 1 / 1.2f)));
        camX = wx0 - (mx - mapW() / 2.0) / zoom;   // zoom around the mouse
        camZ = wz0 - (my - height / 2.0) / zoom;
        return true;
    }

    @Override public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MAP.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    int lastHash;

    @Override
    public void tick() {
        int h = (mine == null ? 0 : 1) + (ours == null ? 0 : 2) + NetClient.s(NetClient.cityMap, "clanName", "").hashCode();
        if (lastHash != 0 && h != lastHash) rebuildWidgets();
        lastHash = h;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public boolean isPauseScreen() { return false; }
}
