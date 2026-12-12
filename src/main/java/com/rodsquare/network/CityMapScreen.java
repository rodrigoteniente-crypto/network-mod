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
public class CityMapScreen extends DeckScreen {
    static double camX = CityPlan.CX, camZ = CityPlan.CZ + 20;
    boolean centred;
    static float zoom = 1.7f;
    static boolean forClan;

    final long openedAt = Util.getMillis();
    double pressX, pressY;
    /** The lot clicked once: its card on the right says what it is and buys it with one button. */
    static long picked = Long.MIN_VALUE; static double pickWx, pickWz;
    boolean pressed, dragging;
    long lastClickAt;
    long lastClickKey = Long.MIN_VALUE, hoverKey = Long.MIN_VALUE;
    String flash = "";
    long flashAt;
    int flashColor = YELLOW;
    long dataAt = -1, newHomeAt;
    boolean hadHome;

    record Home(int i, int j, String name, int lvl, int mx, int mz, int area, int lots, int size, boolean me, boolean clan, boolean ours, int color) {}
    /** A lot that is not its owner's first: whose it is and its square. */
    record Extra(String name, boolean mine, boolean ours, int lvl, int mx, int mz, int area) {}
    final List<Home> homes = new ArrayList<>();
    final Map<Long, Home> byLot = new HashMap<>();
    final Map<Long, Extra> extra = new HashMap<>();
    Home mine, ours, biggest;

    CityMapScreen() { super(Component.literal("LA CIUDAD")); NetClient.send("pcPeek", null); }

    /** The column on the right, and the header's height: the plan lives in what is left. */
    static final int COL = 190, TOP = 36;

    /** 0.73: CIUDAD and MAPA hand each other where they were looking and whether they were centred on you, when you go from one to the other. */
    static long meAt;
    boolean onMe(double mx, double my) { return minecraft.player != null && minecraft.level.dimension() == Plots.WORLD && Math.abs(mx - sx(minecraft.player.getX())) < 8 && Math.abs(my - sy(minecraft.player.getZ())) < 8; }
    static double shX, shZ;
    static boolean shFollow, follow;
    static long shAt;
    static void share(double x, double z, boolean f) { shX = x; shZ = z; shFollow = f; shAt = Util.getMillis(); }
    static boolean shared() { return Util.getMillis() - shAt < 3000; }
    @Override public void removed() { if (minecraft != null && minecraft.level != null && minecraft.level.dimension() == Plots.WORLD) share(camX, camZ, follow); super.removed(); }

    @Override
    void build() {
        NetClient.send("cityMap", null);
        NetClient.cityDirty = false;
        parse();
        tabs(RoomScreen.CIUDAD);
        int x = width - COL + 12, w = COL - 24;
        boolean inCity = minecraft.level.dimension() == Plots.WORLD;
        if (mine != null && inCity) addRenderableWidget(new NButton(x, height - 66, w, 18, ClientEvents.vt("IR A MI CASA"), b -> { NetClient.send("goHome", null); onClose(); }, false).accent(YELLOW));
        if (!NetClient.s(NetClient.cityMap, "clanName", "").isEmpty())
            addRenderableWidget(new NButton(x, height - 46, w, 18, ClientEvents.vt(forClan ? "COMPRO PARA MI CLAN: SÍ" : "COMPRO PARA MI CLAN: NO"), b -> { forClan = !forClan; rebuildWidgets(); }, forClan).accent(0xFF000000 | NetClient.i(NetClient.cityMap, "clanColor", 0xFFD23F)));
        if (inCity && shared()) { shAt = 0; centred = true; camX = shX; camZ = shZ; follow = shFollow; }
        if (inCity) addRenderableWidget(new NButton(x, height - 106, w, 18, ClientEvents.vt(follow ? "CENTRADO EN VOS: SÍ" : "CENTRAR EN VOS"), b -> { follow = !follow; rebuildWidgets(); }, follow).accent(YELLOW));
        if (inCity && !centred && Math.abs(minecraft.player.getZ() - Plots.OZ) < 700) { centred = true; camX = minecraft.player.getX(); camZ = minecraft.player.getZ();   // always opens on you
            if (Math.abs(camX - CityPlan.CX) < 70 && Math.abs(camZ - CityPlan.CZ) < 70) { camX = Plots.OX + (Plots.CELL - Plots.ROAD) / 2.0; camZ = Plots.OZ + (Plots.CELL - Plots.ROAD) / 2.0; zoom = Math.min(mapW(), height - 70) / ((2 * Plots.R + 1) * Plots.CELL + Plots.ROAD + 16f); } }   // from the centre: the whole city at once, to choose where to go
        int nm = WorldMap.marksHere().size();
        if (nm > 0) addRenderableWidget(new NButton(x, height - 86, w, 18, ClientEvents.vt("SACAR " + (nm == 1 ? "LA MARCA" : "LAS " + nm + " MARCAS")), b -> { WorldMap.clearMarks(); rebuildWidgets(); }, false).accent(MUTED));   // the pins of the world map, here too
        addRenderableWidget(new NButton(x, height - 26, w / 2 - 2, 18, ClientEvents.vt("CÓMO ES"), b -> minecraft.setScreen(new TutorialScreen()), false));
        addRenderableWidget(new NButton(x + w / 2 + 2, height - 26, w / 2 - 2, 18, ClientEvents.vt("EL MUNDO"), b -> minecraft.setScreen(new MapScreen()), false));
        Home ph = byLot.get(picked);
        if (ph != null && !ph.me && !ph.ours) {   // someone else's house: a star for it (it shines on the map, and is listed to mark it)
            boolean f = fav(ph.name);
            addRenderableWidget(new NButton(x, height - 112, w, 20, ClientEvents.vt(f ? "★ QUITAR DE FAVORITAS" : "★ AGREGAR A FAVORITAS"), b -> {
                favLoad();
                if (!FAV.remove(ph.name.toLowerCase())) FAV.add(ph.name.toLowerCase());
                favSave(); rebuildWidgets();
            }, f).accent(YELLOW));
        }
        String[] pa = action(picked);
        if (pa[0] != null) addRenderableWidget(new NButton(x, height - 112, w, 20, ClientEvents.vt(pa[0].equals("MEJORAR") ? "AGRANDAR ESTE LOTE" : pa[0].equals("COMPRAR") ? "COMPRAR ACÁ MI CASA" : "SUMAR ESTE LOTE"), b -> { act(picked, sx(pickWx), sy(pickWz)); picked = Long.MIN_VALUE; rebuildWidgets(); }, false).primary(YELLOW));
        NHud.menuOpened(MenuScreen.MAPA);
    }

    void play(net.minecraft.sounds.SoundEvent s, float pitch, float vol) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol)); }
    void play(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> s, float pitch, float vol) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s.value(), pitch, vol)); }

    /** Reads the server's map whenever a new one arrives. */
    void parse() {
        if (NetClient.cityMapAt == dataAt) return;
        dataAt = NetClient.cityMapAt;
        homes.clear(); byLot.clear(); extra.clear(); mine = null; ours = null; biggest = null;
        for (var e : NetClient.arr(NetClient.cityMap, "homes")) {
            JsonObject o = e.getAsJsonObject();
            Home h = new Home(NetClient.i(o, "i", 0), NetClient.i(o, "j", 0), NetClient.s(o, "name", "?"), NetClient.i(o, "lvl", 0), NetClient.i(o, "mx", 4), NetClient.i(o, "mz", 4),
                NetClient.i(o, "area", 8), NetClient.i(o, "lots", 1), NetClient.i(o, "size", 64), NetClient.b(o, "me"), NetClient.b(o, "clan"), NetClient.b(o, "ours"), NetClient.i(o, "color", 0));
            homes.add(h);
            byLot.put(Plots.key(h.i, h.j), h);
            if (h.me) mine = h;
            if (h.ours) ours = h;
            if (biggest == null || h.size > biggest.size) biggest = h;
        }
        for (var e : NetClient.arr(NetClient.cityMap, "extra")) {
            JsonObject o = e.getAsJsonObject();
            long key = Plots.key(NetClient.i(o, "i", 0), NetClient.i(o, "j", 0));
            extra.put(key, new Extra(NetClient.s(o, "name", "?"), NetClient.b(o, "me"), NetClient.b(o, "ours"), NetClient.i(o, "lvl", 3), NetClient.i(o, "mx", 0), NetClient.i(o, "mz", 0), NetClient.i(o, "area", 16)));
        }
        if (mine != null && !hadHome && dataAt > 0 && Util.getMillis() - openedAt > 400) { newHomeAt = Util.getMillis(); play(SoundEvents.PLAYER_LEVELUP, 1.2f, 0.6f); }
        hadHome = mine != null;
    }

    // ------------------------------------------------------------------ geometry

    int mapW() { return width - COL; }
    float midY() { return (height + TOP) / 2f; }
    float sx(double wx) { return (float) (mapW() / 2.0 + (wx - camX) * zoom); }
    float sy(double wz) { return (float) (midY() + (wz - camZ) * zoom); }
    double wx(double sx) { return camX + (sx - mapW() / 2.0) / zoom; }
    double wz(double sy) { return camZ + (sy - midY()) / zoom; }

    /** Lot key under a screen point, or MIN_VALUE on a street / out of the city. */
    long lotAt(double mx, double my) {
        if (mx < 0 || mx >= mapW() || my < TOP) return Long.MIN_VALUE;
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
        return near(key, false);
    }
    /** (As the server.) A lot of yours beside, in front or behind, in the same block; whole: grown to 16×16. */
    boolean near(long key, boolean whole) {
        int i = Plots.ki(key), j = Plots.kj(key);
        for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int ni = i + dd[0], nj = j + dd[1];
            if (Math.floorDiv(ni, Plots.PER) != Math.floorDiv(i, Plots.PER) || Math.floorDiv(nj, Plots.PER) != Math.floorDiv(j, Plots.PER)) continue;
            long n = Plots.key(ni, nj);
            Home h = byLot.get(n);
            Extra x = extra.get(n);
            boolean mine = h != null && (forClan ? h.ours : h.me) || x != null && (forClan ? x.ours : x.mine && !x.ours);
            if (mine && (!whole || Plots.areaOf(h != null ? h.lvl : x.lvl) >= Plots.LOT)) return true;
        }
        return false;
    }

    /** What a double click on this lot would do, and why not. {verb, reason} — verb null when nothing. */
    String[] action(long key) {
        if (key == Long.MIN_VALUE) return new String[]{null, ""};
        if (Plots.central(key)) return new String[]{null, "EL CENTRO DE LA CIUDAD: NO SE VENDE"};
        Home h = byLot.get(key);
        Extra x = extra.get(key);
        if (h != null && (forClan ? h.ours : h.me) || x != null && (forClan ? x.ours : x.mine && !x.ours)) {   // one of yours: its next size
            int lvl = h != null ? h.lvl : x.lvl, next = lvl >= Plots.LOT_MAX ? 0 : Plots.upCost(lvl), to = Plots.areaOf(lvl + 1);
            return next > 0 ? new String[]{"MEJORAR", "DOBLE CLICK: AGRANDAR A " + to + "×" + to + " · " + next + " DIAMANTES GUARDADOS"} : new String[]{null, "LOTE COMPLETO · 16×16"};
        }
        if (h != null || x != null) return new String[]{null, "ES DE " + (h != null ? h.name : x.name).toUpperCase()};
        int price = NetClient.i(NetClient.cityMap, "price", Plots.HOME_PRICE), have = NetClient.i(NetClient.cityMap, "have", 0);
        if (buyer()) {
            if (have < price && !NetClient.b(NetClient.cityMap, "op")) return new String[]{null, "TU CASA CUESTA " + price + " DIAMANTES · TENÉS " + have + ", TE FALTAN " + (price - have)};
            return new String[]{"COMPRAR", "DOBLE CLICK: TU CASA ACÁ · " + price + " DIAMANTES"};
        }
        int lot = NetClient.i(NetClient.cityMap, "lotPrice", Plots.LOT_PRICE);
        if (have < lot && !NetClient.b(NetClient.cityMap, "op")) return new String[]{null, "SUMAR ESTE LOTE CUESTA " + lot + " DIAMANTES · TENÉS " + have};
        return new String[]{"SUMAR", "DOBLE CLICK: " + (touches(key) ? "SUMAR ESTE LOTE" : "COMPRAR ESTE TERRENO APARTE") + " · " + lot + " DIAMANTES"};
    }

    // ------------------------------------------------------------------ drawing

    @Override
    void drawUi(GuiGraphics g, int mx, int my, float pt) {
        parse();
        if (follow && !dragging && minecraft.player != null && minecraft.level.dimension() == Plots.WORLD) { camX = minecraft.player.getX(); camZ = minecraft.player.getZ(); }   // (0.73) centred on you
        if (NetClient.cityDirty) { NetClient.cityDirty = false; NetClient.send("cityMap", null); }
        long now = Util.getMillis();
        g.fill(0, 0, width, height, 0xFF050505);
        scissor(g, 0, TOP, mapW(), height);   // on the notebook the plan is cut in its own units: nothing is lost at any window size
        map(g, mx, my, now);
        unscissor(g);
        title(g, now);
        side(g, now);
        header(g, easeOut((now - openedAt) / 300f));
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
            if (sx(bx + Plots.CELL) < 0 || sx(bx - Plots.ROAD) > mapW() || sy(bz + Plots.CELL) < 0 || sy(bz - Plots.ROAD) > height) continue;   // off the screen: not drawn (the city is 11×11 blocks now)
            float rv = reveal(now, bx + 32, bz + 32);
            if (rv <= 0) continue;
            // streets around the block
            g.fill(Math.round(sx(bx - Plots.ROAD)), Math.round(sy(bz - Plots.ROAD)), Math.round(sx(bx + Plots.CELL)), Math.round(sy(bz + Plots.CELL)), alpha(0xFF111111, rv));
            boolean far = zoom < 1.5f;   // the whole city at once: the free lots are one dark square per block (0.72.1: it dragged, two thousand lots drawn one by one)
            if (far) g.fill(Math.round(sx(bx)), Math.round(sy(bz)), Math.round(sx(bx + Plots.PER * Plots.LOT)), Math.round(sy(bz + Plots.PER * Plots.LOT)), alpha(0xFF0B0B0B, rv));
            for (int i = 0; i < Plots.PER; i++) for (int j = 0; j < Plots.PER; j++) {
                int li = bi * Plots.PER + i, lj = bj * Plots.PER + j;
                long lk = Plots.key(li, lj);
                if (far && lk != hoverKey && lk != picked && !byLot.containsKey(lk) && !extra.containsKey(lk)) continue;
                lot(g, li, lj, rv, now, mx, my);
            }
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
        for (JsonObject o : TvClient.live) {   // the TVs on now: a click on one marks it, to go and see it
            if (!WorldMap.CITY.equals(NetClient.s(o, "d", ""))) continue;
            int ox = Math.round(sx(NetClient.i(o, "x", 0) + 0.5)), oy = Math.round(sy(NetClient.i(o, "z", 0) + 0.5));
            if (ox < -20 || ox > mapW() + 20 || oy < TOP - 20 || oy > height + 20) continue;
            float p = (now % 1200) / 1200f;
            int rr = 6 + Math.round(p * 10);
            g.renderOutline(ox - rr, oy - rr, rr * 2 + 1, rr * 2 + 1, alpha(RED, 1 - p));
            g.fill(ox - 8, oy - 6, ox + 9, oy + 7, 0xFF000000);
            g.fill(ox - 7, oy - 5, ox + 8, oy + 6, RED);
            label(g, "TV", ox - 5, oy - 3, 0.85f, TEXT);
            String n = "TELE DE " + NetClient.s(o, "n", "?").toUpperCase(), t = NetClient.s(o, "t", "");
            g.fill(ox + 11, oy - 6, ox + 15 + Math.max(width(n, 0.75f), t.isEmpty() ? 0 : width(t, 0.7f)), oy + (t.isEmpty() ? 5 : 13), 0xE0070707);
            label(g, n, ox + 13, oy - 4, 0.75f, RED);
            if (!t.isEmpty()) label(g, t.length() > 30 ? t.substring(0, 29) + "…" : t, ox + 13, oy + 5, 0.7f, SOFT);
        }
        WorldMap.load();
        for (WorldMap.Mark m : WorldMap.MARKS) {   // your marks: a pin each, with its name (and in the world, a pin to walk to)
            if (!m.dim().equals(WorldMap.CITY)) continue;
            int ox = Math.round(sx(m.x() + 0.5)), oy = Math.round(sy(m.z() + 0.5));
            if (ox < -40 || ox > mapW() + 40 || oy < TOP - 40 || oy > height + 40) continue;
            float bob = (float) Math.sin(now / 250.0) * 2;
            g.fill(ox - 1, Math.round(oy - 14 + bob), ox + 2, oy, m.color());
            g.fill(ox - 5, Math.round(oy - 22 + bob), ox + 6, Math.round(oy - 12 + bob), m.color());
            g.renderOutline(ox - 6, Math.round(oy - 23 + bob), 12, 12, 0xFF000000);
            int tw = width(m.name(), 0.75f);
            g.fill(ox + 8, Math.round(oy - 22 + bob), ox + 12 + tw, Math.round(oy - 13 + bob), 0xE0070707);
            label(g, m.name(), ox + 10, Math.round(oy - 21 + bob), 0.75f, m.color());
        }
        favList(g, mx, my, now);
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
        if (x1 < 0 || x0 > mapW() || y1 < 0 || y0 > height) return;
        if (key == picked) { int p = 2 + (int) (now / 250 % 2); g.renderOutline(x0 - p, y0 - p, x1 - x0 + 2 * p, y1 - y0 + 2 * p, YELLOW); }   // the one you clicked
        Home h = byLot.get(key);
        Extra ex = extra.get(key);
        boolean hot = key == hoverKey;
        String[] act = hot ? action(key) : null;
        if (h == null && ex == null) {   // free
            g.fill(x0, y0, x1, y1, alpha(hot && act[0] != null ? 0xFF1A1810 : 0xFF0B0B0B, rv));
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, alpha(hot && act[0] != null ? 0xFF6A5A20 : 0xFF222222, rv));
            if (hot && act[0] != null) {   // the square follows the mouse: that's where it goes
                int[] q = spot(i, j, mx, my);
                float qx = sx(lx + q[0]), qz = sy(lz + q[1]), qs = 8 * zoom;
                float p = 0.5f + 0.5f * (float) Math.sin(now / 160.0);
                g.fill(Math.round(qx), Math.round(qz), Math.round(qx + qs), Math.round(qz + qs), alpha(YELLOW, 0.18f + 0.12f * p));
                dashed(g, qx, qz, qs, alpha(YELLOW, 0.9f), now);
                label(g, "8×8", Math.round(qx + 2), Math.round(qz + 2), 0.75f, YELLOW);
            }
            return;
        }
        if (h == null) {   // one more lot of somebody's: its own square, like a house's but without the name
            int ec = ex.mine ? YELLOW : 0xFF8A8A86;
            g.fill(x0, y0, x1, y1, alpha(ex.mine ? 0xFF16140C : 0xFF151515, rv));
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, alpha(0xFF2A2A2A, rv));
            float es = ex.area * zoom * pop, exx = sx(lx + ex.mx + ex.area / 2.0) - es / 2, ez = sy(lz + ex.mz + ex.area / 2.0) - es / 2;
            g.fill(Math.round(exx), Math.round(ez), Math.round(exx + es), Math.round(ez + es), alpha(ec, (ex.mine ? 0.35f : 0.28f) * rv));
            g.renderOutline(Math.round(exx), Math.round(ez), Math.max(1, Math.round(es)), Math.max(1, Math.round(es)), alpha(ec, rv));
            if (hot) g.renderOutline(Math.round(exx) - 2, Math.round(ez) - 2, Math.round(es) + 4, Math.round(es) + 4, alpha(TEXT, 0.6f));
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
        if (!mineH && fav(h.name)) {   // a favourite: it shines, with its star
            float f = 0.5f + 0.5f * (float) Math.sin(now / 220.0);
            g.renderOutline(Math.round(qx) - 3, Math.round(qz) - 3, Math.round(qs) + 6, Math.round(qs) + 6, alpha(0xFFFFF4C2, (0.45f + 0.55f * f) * rv));
            label(g, "★", Math.round(qx + qs / 2) - 3, Math.round(qz) - 13, 1.2f, alpha(YELLOW, rv));
        }
        if (mineH && h.me && now - newHomeAt < 1600) {   // a ring going out from a house you just bought
            float f = (now - newHomeAt) / 1600f;
            int rr = Math.round(qs / 2 + f * 60);
            g.renderOutline(Math.round(qx + qs / 2) - rr, Math.round(qz + qs / 2) - rr, rr * 2, rr * 2, alpha(YELLOW, 1 - f));
        }
        if (zoom >= 1.1f) {
            String n = h.me ? "VOS" : h.name.toUpperCase();
            float sc = zoom >= 2.4f ? 1f : 0.75f;
            int tw = width(n, sc);
            int tx = Math.round(cx - tw / 2f), ty = Math.round(sy(lz + 16)) - Math.round(9 * sc) - 1;
            g.fill(tx - 2, ty - 1, tx + tw + 2, ty + Math.round(8 * sc) + 1, alpha(0xE0070707, rv));
            label(g, n, tx, ty, sc, alpha(mineH ? YELLOW : SOFT, rv));
        }
        if (zoom >= 2.2f && qs > 18) Houses.draw(g, qx + qs / 2 - 7, qz + qs / 2 - 9, 14, Houses.stage(h.size), 0, rv * 0.9f, now);
    }

    /** Where the 8x8 square goes inside lot (i, j) for the mouse at (mx, my): its top-left corner in lot blocks. */
    int[] spot(int i, int j, double mx, double my) {
        int lx = (int) Math.floor(wx(mx)) - Plots.lotX(i), lz = (int) Math.floor(wz(my)) - Plots.lotZ(j);
        return new int[]{Math.max(1, Math.min(7, lx - 4)), Math.max(1, Math.min(7, lz - 4))};   // one block clear of the lot's edge, as the server places it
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

    /** The centre: dark ground, its buildings (the corridors are the dark between them), the pozo breathing red. */
    void center(GuiGraphics g, long now) {
        float rv = reveal(now, CityPlan.CX, CityPlan.CZ);
        if (rv <= 0) return;
        int x0 = CityPlan.CX - 68, z0 = CityPlan.CZ - 68;
        g.fill(Math.round(sx(x0)), Math.round(sy(z0)), Math.round(sx(x0 + 136)), Math.round(sy(z0 + 136)), alpha(0xFF0A0A0A, rv));
        // the four buildings: each one plain L (its tower and its low wing together), one thin line round it, the tower's letter on it
        int[][] ms = CityPlan.MASSES;
        for (int pass = 0; pass < 2; pass++) for (int k = 0; k < ms.length; k++) {
            int[] m = ms[k], o = ms[k ^ 1];   // (o: the other half of the same building)
            float ra = reveal(now, CityPlan.CX + (m[0] + m[2]) / 2.0, CityPlan.CZ + (m[1] + m[3]) / 2.0);
            if (ra <= 0) continue;
            int bx0 = Math.round(sx(CityPlan.CX + m[0])), bz0 = Math.round(sy(CityPlan.CZ + m[1])), bx1 = Math.round(sx(CityPlan.CX + m[2] + 1)), bz1 = Math.round(sy(CityPlan.CZ + m[3] + 1));
            if (pass == 0) { g.fill(bx0, bz0, bx1, bz1, alpha(0xFF4A4A4A, ra)); continue; }
            g.fill(bx0 + 1, bz0 + 1, bx1 - 1, bz1 - 1, alpha(0xFF1E1E1E, ra));
            int ax = Math.round(sx(CityPlan.CX + Math.max(m[0], o[0]))) + 1, bx = Math.round(sx(CityPlan.CX + Math.min(m[2], o[2]) + 1)) - 1;
            if (m[3] + 1 == o[1]) g.fill(ax, bz1 - 1, bx, bz1 + 1, alpha(0xFF1E1E1E, ra));   // no line where the two halves touch
            if (o[3] + 1 == m[1]) g.fill(ax, bz0 - 1, bx, bz0 + 1, alpha(0xFF1E1E1E, ra));
            if (m[5] == -1 && zoom > 0.6f) { String n = "" + "ABCD".charAt(k / 2); label(g, n, (bx0 + bx1) / 2 - Math.round(width(n, 1f) / 2f), (bz0 + bz1) / 2 - 4, 1f, alpha(0xFF8A8A86, ra)); }
        }
        // the lift in the middle is the only red thing: the giant screens are four short lines over the corridors' mouths, clear of the buildings
        int[][] screens = {{-6, -28, 12, 2}, {-6, 26, 12, 2}, {-28, -6, 2, 12}, {26, -6, 2, 12}};
        for (int[] q : screens)
            g.fill(Math.round(sx(CityPlan.CX + q[0])), Math.round(sy(CityPlan.CZ + q[1])), Math.round(sx(CityPlan.CX + q[0] + q[2])), Math.round(sy(CityPlan.CZ + q[1] + q[3])), alpha(RED, rv * 0.9f));
        float cx = sx(CityPlan.CX + 0.5), cz = sy(CityPlan.CZ + 0.5);
        for (int ring = 3; ring >= 0; ring--) {
            float f = ((now / 900f) + ring * 0.25f) % 1f, s = (4 + ring * 3 + f * 3) * zoom;
            g.renderOutline(Math.round(cx - s), Math.round(cz - s), Math.round(s * 2), Math.round(s * 2), alpha(RED, (1 - f) * 0.7f * rv));
        }
        g.fill(Math.round(cx - 3.5f * zoom), Math.round(cz - 3.5f * zoom), Math.round(cx + 3.5f * zoom), Math.round(cz + 3.5f * zoom), alpha(RED, rv));
        String s = "EL EXTERIOR";
        label(g, s, Math.round(cx - width(s, 1f) / 2f), Math.round(cz + 6 * zoom), 1f, alpha(RED, rv));
    }

    /** Over the plan: its name and the goal, typed out; in the corner, what the colours mean. */
    void title(GuiGraphics g, long now) {
        float a = easeOut((now - openedAt - 100) / 400f);
        g.fillGradient(0, TOP, mapW(), TOP + 52, 0xF0050505, 0);
        label(g, "LA CIUDAD", 14, TOP + 6, 2f, alpha(TEXT, a));
        String[][] legend = {{"■", "TU CASA", "y"}, {"■", "DE OTRO", "g"}, {"□", "LIBRE", "d"}};
        int lx = 10, ly = height - 14;
        g.fill(0, ly - 5, mapW(), height, alpha(0xE0050505, a));
        for (String[] l : legend) {
            int c = l[2].equals("y") ? YELLOW : l[2].equals("g") ? 0xFF8A8A86 : 0xFF4A4A4A;
            label(g, l[0], lx, ly, 1f, alpha(c, a));
            label(g, l[1], lx + 10, ly, 1f, alpha(SOFT, a));
            lx += 22 + width(l[1], 1f);
        }
        String how = "RUEDA: ZOOM  ·  ARRASTRÁ: MOVER  ·  CLICK EN UN LOTE: VER Y COMPRAR";
        label(g, how, mapW() - 10 - width(how, 1f), ly, 1f, alpha(MUTED, a));
    }

    /** Right column: your house, the city in numbers, who has the biggest houses, you against everybody. */
    void side(GuiGraphics g, long now) {
        try { sideBody(g, now); } finally { card(g, now); }
    }
    void sideBody(GuiGraphics g, long now) {
        int x = width - COL, w = COL;
        float a = easeOut((now - openedAt - 250) / 400f);
        g.fill(x, TOP, width, height, alpha(0xFF0C0C0C, a));
        g.fill(x, TOP, x + 1, height, alpha(LINE, a));
        int px = x + 12, y = TOP + 8, pw = w - 24;
        JsonObject cm = NetClient.cityMap;
        Home h = forClan ? ours : mine;
        label(g, forClan ? "CASA DEL CLAN" : "TU CASA", px, y, 1f, alpha(MUTED, a));
        if (h != null) {
            Houses.draw(g, px, y + 11, 30, Houses.stage(h.size), 0, a, now);
            label(g, h.lots + (h.lots == 1 ? " LOTE" : " LOTES"), px + 36, y + 12, 1.5f, alpha(YELLOW, a));
            body(g, h.size + " bloques para construir", px + 36, y + 30, alpha(SOFT, a));
        } else {
            Houses.draw(g, px, y + 11, 30, 0, 1, a, now);
            label(g, "ELEGÍ DÓNDE", px + 36, y + 12, 1.5f, alpha(YELLOW, a));
            body(g, "doble click en un lote · " + NetClient.i(cm, "price", Plots.HOME_PRICE), px + 36, y + 30, alpha(SOFT, a));
        }
        ClientEvents.icon(g, Items.DIAMOND, px, y + 44, 0.75f);
        body(g, NetClient.i(cm, "have", 0) + " en mano · " + NetClient.i(cm, "safe", 0) + " guardados", px + 14, y + 46, alpha(CYAN, a));
        y += 62;
        // the city in three numbers
        g.fill(px, y - 4, px + pw, y - 3, alpha(LINE, a));
        boolean inCity = minecraft.level != null && minecraft.level.dimension() == Plots.WORLD;
        int here = NetClient.arr(cm, "players").size() + (inCity ? 1 : 0);
        int online = Math.max(NetClient.i(cm, "online", 0), here);
        String[][] nums = {{String.valueOf(online), "ONLINE"}, {String.valueOf(here), "EN LA CIUDAD"}, {String.valueOf(homes.size()), "CASAS"}};
        for (int i = 0; i < 3; i++) {
            int nx = px + i * (pw / 3);
            if (i == 0) g.fill(nx, y + 6, nx + 6, y + 12, alpha(online > 0 ? GREEN : MUTED, a));
            label(g, nums[i][0], nx + (i == 0 ? 10 : 0), y, 2f, alpha(TEXT, a));
            label(g, nums[i][1], nx, y + 20, 0.75f, alpha(MUTED, a));
        }
        y += 34;
        // who has the biggest houses
        g.fill(px, y - 4, px + pw, y - 3, alpha(LINE, a));
        label(g, "LAS CASAS MÁS GRANDES", px, y, 1f, alpha(TEXT, a));
        List<Home> top = new ArrayList<>(homes);
        top.sort((p, q) -> Integer.compare(q.size, p.size));
        label(g, "BLOQUES", px + pw - width("BLOQUES", 0.75f), y + 2, 0.75f, alpha(MUTED, a));
        if (top.isEmpty()) body(g, "todavía no hay ninguna", px, y + 13, alpha(MUTED, a));
        for (int i = 0; i < Math.min(5, top.size()); i++) {
            Home o = top.get(i);
            float ra = easeOut((now - openedAt - 400 - i * 70) / 300f) * a;
            int ry = y + 13 + i * 11, c = o.me || o.ours ? YELLOW : i == 0 ? TEXT : SOFT;
            if (o.me || o.ours) g.fill(px - 3, ry - 1, px + pw, ry + 9, alpha(0xFF2A2410, ra));
            label(g, String.valueOf(i + 1), px, ry, 1f, alpha(i == 0 ? YELLOW : MUTED, ra));
            String n = (o.me ? "VOS" : o.name.toUpperCase());
            label(g, n.length() > 14 ? n.substring(0, 13) + "…" : n, px + 12, ry, 1f, alpha(c, ra));
            String sz = String.valueOf(o.size);
            label(g, sz, px + pw - width(sz, 1f), ry, 1f, alpha(c, ra));
        }
        y += 13 + 5 * 11 + 6;
        g.fill(px, y - 4, px + pw, y - 3, alpha(LINE, a));
        if (picked != Long.MIN_VALUE) return;   // (the lot's card takes this space)
        label(g, "VOS CONTRA LA CIUDAD", px, y, 1f, alpha(TEXT, a));
        List<Integer> sizes = new ArrayList<>();
        for (Home o : homes) sizes.add(o.size);
        sizes.sort((p, q) -> q - p);
        Houses.chart(g, px, y + 11, pw, Math.max(24, (picked != Long.MIN_VALUE ? height - 170 : height - 92) - (y + 11)), h == null ? 64 : h.size, h != null, sizes, a, easeOut((now - openedAt - 500) / 900f));
    }

    /** The picked lot: whose it is, how big, and what it costs; the button under it does it. */
    void card(GuiGraphics g, long now) {
        if (picked == Long.MIN_VALUE) return;
        int px = width - COL + 12, pw = COL - 24, y = height - 156;
        String[] a = action(picked);
        Home h = byLot.get(picked);
        Extra ex = extra.get(picked);
        g.fill(px - 4, y - 4, px + pw + 4, y + 40, 0xFF141414);
        g.renderOutline(px - 4, y - 4, pw + 8, 44, a[0] != null ? YELLOW : LINE);
        int area = h != null ? h.area : ex != null ? ex.area() : 8;
        label(g, "LOTE " + Plots.ki(picked) + "·" + Plots.kj(picked) + "  ·  " + area + "×" + area, px, y, 1.1f, a[0] != null ? YELLOW : TEXT);
        String who = Plots.central(picked) ? "el centro" : h != null ? "de " + h.name : ex != null ? "de " + ex.name() : "libre";
        body(g, who, px, y + 13, SOFT);
        String r = a[1].replace("DOBLE CLICK: ", "");
        body(g, r.length() > 34 ? r.substring(0, 33) + "…" : r.toLowerCase(), px, y + 25, a[0] != null ? YELLOW : MUTED);
    }

    // ------------------------------------------------------------------ input

    @Override
    boolean down(double mx, double my, int button) {
        if (super.down(mx, my, button)) return true;
        if (button == 0 && onMe(mx, my)) {   // (0.73.2) twice on your own square: centred on you, and it follows you (as CENTRAR)
            if (Util.getMillis() - meAt < 400) { follow = true; camX = minecraft.player.getX(); camZ = minecraft.player.getZ(); meAt = 0; rebuildWidgets(); return true; }
            meAt = Util.getMillis();
        }
        if (button == 0 && marked(mx, my)) return true;   // a TV or a favourite: marked, to go there
        if (mx >= mapW() || my < TOP) return false;
        pressed = true; dragging = false; pressX = mx; pressY = my;
        return true;
    }

    @Override
    boolean up(double mx, double my, int button) {
        boolean wasDrag = dragging, wasPressed = pressed;
        pressed = false; dragging = false;
        if (super.up(mx, my, button)) return true;
        if (!wasPressed) return false;
        if (wasDrag || mx >= mapW() || button != 0) return true;
        long key = lotAt(mx, my), now = Util.getMillis();
        if (key == lastClickKey && now - lastClickAt < 380) { act(key, mx, my); lastClickAt = 0; }
        else { lastClickKey = key; lastClickAt = now; picked = key; pickWx = wx(mx); pickWz = wz(my); rebuildWidgets(); if (key != Long.MIN_VALUE) play(SoundEvents.NOTE_BLOCK_BIT, 1.5f, 0.2f); }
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
            case "MEJORAR" -> { NetClient.send("houseUp", Map.of("clan", forClan, "i", i, "j", j)); say("AGRANDANDO…", YELLOW); }
            case "COMPRAR" -> {
                int[] q = spot(i, j, mx, my);
                NetClient.send("buyLot", Map.of("i", i, "j", j, "x", q[0] + 4, "z", q[1] + 4, "clan", forClan));
                say("COMPRANDO…", YELLOW);
            }
            default -> {
                int[] q = spot(i, j, mx, my);
                NetClient.send("buyLot", Map.of("i", i, "j", j, "x", q[0] + 4, "z", q[1] + 4, "clan", forClan));
                say("SUMANDO EL LOTE…", YELLOW);
            }
        }
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3f, 0.9f);
    }

    void say(String s, int color) { flash = s; flashAt = Util.getMillis(); flashColor = color; }
    void rebuild() { rebuildWidgets(); }

    // ------------------------------------------------------------------ favourites and TVs: a mark to go there

    /** The houses you starred, by their owner's name (kept on this PC). */
    static final java.util.Set<String> FAV = new java.util.LinkedHashSet<>();
    static boolean favLoaded;
    static java.nio.file.Path favFile() { return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("network-favoritas.txt"); }
    static void favLoad() {
        if (favLoaded) return;
        favLoaded = true;
        try { for (String s : java.nio.file.Files.readAllLines(favFile())) if (!s.isBlank()) FAV.add(s.trim().toLowerCase()); } catch (Exception ignored) { }
    }
    static void favSave() { try { java.nio.file.Files.write(favFile(), FAV); } catch (Exception ignored) { } }
    static boolean fav(String name) { favLoad(); return FAV.contains(name.toLowerCase()); }
    List<Home> favs() { favLoad(); List<Home> out = new ArrayList<>(); for (Home h : homes) if (!h.me && !h.ours && FAV.contains(h.name.toLowerCase())) out.add(h); return out; }
    static int[] favRow(int k) { return new int[]{10, TOP + 72 + k * 14, 180, 13}; }

    /** Over the plan, top left: your favourites, each with MARCAR. */
    void favList(GuiGraphics g, int mx, int my, long now) {
        List<Home> f = favs();
        if (f.isEmpty()) return;
        int n = Math.min(6, f.size());
        g.fill(6, TOP + 56, 194, TOP + 74 + n * 14, 0xE0070707);
        g.renderOutline(6, TOP + 56, 188, 18 + n * 14, 0xFF2A2410);
        label(g, "★ FAVORITAS", 10, TOP + 60, 1f, YELLOW);
        for (int k = 0; k < n; k++) {
            int[] r = favRow(k);
            boolean over = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            String nm = f.get(k).name.toUpperCase();
            label(g, nm.length() > 16 ? nm.substring(0, 15) + "…" : nm, r[0] + 2, r[1] + 3, 0.85f, over ? TEXT : SOFT);
            int bx = r[0] + r[2] - 50;
            g.fill(bx, r[1], bx + 48, r[1] + r[3], over ? YELLOW : 0xFF2A2410);
            label(g, "MARCAR", bx + 6, r[1] + 3, 0.75f, over ? 0xFF000000 : YELLOW);
        }
    }

    /** A click on a TV of the plan, or on a favourite of the list: a mark there (seen in the world), to go. */
    boolean marked(double mx, double my) {
        List<Home> f = favs();
        for (int k = 0; k < Math.min(6, f.size()); k++) {
            int[] r = favRow(k);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                Home h = f.get(k);
                WorldMap.addMark(WorldMap.CITY, Plots.lotX(h.i) + h.mx + h.area / 2, Plots.lotZ(h.j) + h.mz + h.area / 2, YELLOW, "CASA DE " + h.name.toUpperCase());
                say("MARCADA: LA CASA DE " + h.name.toUpperCase(), YELLOW);
                play(SoundEvents.NOTE_BLOCK_BELL, 1.4f, 0.4f);
                return true;
            }
        }
        for (JsonObject o : TvClient.live) {
            if (!WorldMap.CITY.equals(NetClient.s(o, "d", ""))) continue;
            float ox = sx(NetClient.i(o, "x", 0) + 0.5), oy = sy(NetClient.i(o, "z", 0) + 0.5);
            if (Math.abs(mx - ox) > 9 || Math.abs(my - oy) > 8) continue;
            String n = NetClient.s(o, "n", "?").toUpperCase();
            WorldMap.addMark(WorldMap.CITY, NetClient.i(o, "x", 0), NetClient.i(o, "z", 0), RED, "TELE DE " + n);
            say("MARCADA: LA TELE DE " + n + " · SEGUÍ EL PIN", RED);
            play(SoundEvents.NOTE_BLOCK_BELL, 1.4f, 0.4f);
            return true;
        }
        return false;
    }

    @Override
    boolean dragged(double mx, double my, int button, double dx, double dy) {
        if (super.dragged(mx, my, button, dx, dy)) return true;
        if (!pressed) return false;
        if (!dragging && Math.hypot(mx - pressX, my - pressY) > 3) dragging = true;
        if (dragging) { camX -= dx / zoom; camZ -= dy / zoom; if (follow) { follow = false; rebuildWidgets(); } }
        return true;
    }

    @Override
    boolean wheeled(double mx, double my, double sx, double sy) {
        if (mx >= mapW() || my < TOP) return super.wheeled(mx, my, sx, sy);
        double wx0 = wx(mx), wz0 = wz(my);
        zoom = Math.max(0.3f, Math.min(5f, zoom * (sy > 0 ? 1.2f : 1 / 1.2f)));
        camX = wx0 - (mx - mapW() / 2.0) / zoom;   // zoom around the mouse
        camZ = wz0 - (my - midY()) / zoom;
        return true;
    }

    @Override int tabIndex() { return RoomScreen.CIUDAD; }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientEvents.MAP.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    int lastHash;

    @Override
    public void tick() {
        super.tick();
        int h = (mine == null ? 0 : 1) + (ours == null ? 0 : 2) + NetClient.s(NetClient.cityMap, "clanName", "").hashCode();
        if (lastHash != 0 && h != lastHash) rebuildWidgets();
        lastHash = h;
    }
}
