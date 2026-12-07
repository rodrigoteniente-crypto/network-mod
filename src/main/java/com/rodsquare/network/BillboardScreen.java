package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The admin's floating editor for one city screen (or, with no screen, just the image bank). It sits on the right so
 * the screen itself stays in view behind it. Above: what that screen shows now (click one to take it off), its effect,
 * the chat and the shared pool. Below: the bank of images and GIFs (click to put one on the screen, right-click to
 * delete it from the bank). New files go into the bank with the button or by dropping them on the window.
 */
final class BillboardScreen extends Screen {
    static final int PW = 252, TW = 44, TH = 32, COLS = 5, ROWS = 3, OWN = 26;
    final int idx;
    float k = 1;
    int page, seen;
    final long openedAt = Util.getMillis();

    BillboardScreen(int idx) { super(Component.literal("CARTEL")); this.idx = idx; }

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "…" : s; }
    CityPlan.Spec spec() { return CityPlan.Spec.parse(NetClient.screens.get(Integer.toString(idx))); }
    int px() { return width - PW - 12; }
    int bankY() { return idx >= 0 ? 146 : 76; }
    /** The bank's second page: the images that every screen of the city shows at random while it is on. */
    static boolean azar;
    static List<String> chosen() { String v = NetClient.cfg.getOrDefault("randKeys", ""); return v.isEmpty() ? new java.util.ArrayList<>() : new java.util.ArrayList<>(List.of(v.split(","))); }
    static boolean azarOn() { return "on".equals(NetClient.cfg.get("randAll")); }

    @Override
    protected void init() {
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / 600f, realH / 330f));
        width = Math.round(realW / k); height = Math.round(realH / k);
        int x = px();
        if (idx >= 0) {
            CityPlan.Spec sp = spec();
            addRenderableWidget(new NButton(x + 10, 98, 120, 18, ClientEvents.vt("EFECTO: " + CityPlan.FX[sp.fx()]), b -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "fx")), false).accent(BONE));
            addRenderableWidget(new NButton(x + 134, 98, 52, 18, ClientEvents.vt("CHAT"), b -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "chat")), sp.chat()).accent(RED));
            addRenderableWidget(new NButton(x + 190, 98, 52, 18, ClientEvents.vt("AZAR"), b -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "rand")), sp.rand()).accent(RED));
            NButton clear = addRenderableWidget(new NButton(x + 10, 120, 74, 18, ClientEvents.vt("VACIAR"), b -> NetClient.send("adminScreen", Map.of("idx", idx, "media", "")), false).accent(MUTED));
            clear.active = NetClient.screens.containsKey(Integer.toString(idx));
            addRenderableWidget(new NButton(x + 88, 120, 96, 18, ClientEvents.vt("IR AL CARTEL"), b -> { NetClient.send("adminGo", Map.of("idx", idx)); onClose(); }, false).accent(MUTED));
        }
        if (idx < 0) {
            addRenderableWidget(new NButton(x + 10, 50, 60, 18, ClientEvents.vt("BANCO"), b -> { azar = false; rebuildWidgets(); }, !azar));
            addRenderableWidget(new NButton(x + 74, 50, 86, 18, ClientEvents.vt("AZAR TOTAL"), b -> { azar = true; rebuildWidgets(); }, azar));
            if (azar) addRenderableWidget(new NButton(x + PW - 96, 50, 86, 18, ClientEvents.vt(azarOn() ? "ENCENDIDO" : "APAGADO"), b -> NetClient.send("adminCfg", Map.of("k", "randAll", "v", azarOn() ? "off" : "on")), azarOn()).accent(RED));
        }
        int by = bankY() + 16 + ROWS * (TH + 4) + 2;
        addRenderableWidget(new NButton(x + 10, by, 120, 18, ClientEvents.vt("SUBIR AL BANCO"), b -> upload(), false).primary(RED));
        int pages = Math.max(1, (NetClient.bank.size() + COLS * ROWS - 1) / (COLS * ROWS));
        page = Math.max(0, Math.min(page, pages - 1));
        NButton prev = addRenderableWidget(new NButton(x + PW - 66, by, 26, 18, ClientEvents.vt("<"), b -> { page--; rebuildWidgets(); }, false));
        NButton next = addRenderableWidget(new NButton(x + PW - 36, by, 26, 18, ClientEvents.vt(">"), b -> { page++; rebuildWidgets(); }, false));
        prev.active = page > 0;
        next.active = page < pages - 1;
        addRenderableWidget(new NButton(x + PW - 62, 24, 52, 16, ClientEvents.vt("CERRAR"), b -> onClose(), false));
    }

    /** A file from the dialog (or dropped on the window) goes to the server and into the bank. */
    void upload() {
        java.nio.file.Path p = Pick.file();
        if (p == null) { NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "BANCO", "ARRASTRÁ EL ARCHIVO|Soltá el PNG, JPG, WEBP o GIF sobre la ventana del juego.")); return; }
        take(p);
    }

    void take(java.nio.file.Path p) {
        try {
            String key = Images.importFile(p);
            MenuScreen.PENDING_SCREEN.put(key, -1);
            Images.upload(key);
            NetworkMod.toasts.add(new NetworkMod.Toast(0xD8C8A8, "BANCO", "SUBIENDO|" + p.getFileName()));
        } catch (Exception e) {
            NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "BANCO", "NO SE PUDO|" + (e.getMessage() == null ? "No se pudo abrir el archivo." : e.getMessage())));
        }
    }

    @Override public void onFilesDrop(List<java.nio.file.Path> files) { for (java.nio.file.Path p : files) take(p); }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        int mx = Math.round(rmx / k), my = Math.round(rmy / k);
        float a = easeOut((Util.getMillis() - openedAt) / 220f);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        int x = px(), bottom = bankY() + 16 + ROWS * (TH + 4) + 26;
        g.fill(x, 18, x + PW, bottom, alpha(0xFF070707, 0.92f * a));
        g.renderOutline(x, 18, PW, bottom - 18, alpha(LINE, a));
        g.fill(x, 18, x + 2, bottom, alpha(RED, a));
        String title = idx < 0 ? "BANCO DE IMÁGENES" : String.format("CARTEL %02d · %s", idx, cut(CityPlan.name(idx), 22));
        label(g, title, x + 10, 26, 1.3f, alpha(TEXT, a));
        if (idx >= 0) {
            List<String> keys = spec().keys();
            body(g, keys.isEmpty() ? "Sin imágenes: muestra su animación." : "Se turnan cada 8 s. Click: quitar.", x + 10, 46, alpha(MUTED, a));
            for (int i = 0; i < keys.size(); i++) thumb(g, keys.get(i), x + 10 + i * (OWN + 3), 60, OWN, OWN, mx, my, a);
        } else body(g, azar ? "Click: elegir. Encendido, TODOS los carteles muestran estas al azar." : "Subí acá y elegí después en cada cartel.", x + 10, 40, alpha(MUTED, a));
        List<String> pick = idx < 0 && azar ? chosen() : List.of();
        int y = bankY();
        label(g, "BANCO · " + NetClient.bank.size(), x + 10, y, 1f, alpha(SOFT, a));
        body(g, idx >= 0 ? "click: al cartel · derecho: borrar" : "click derecho: borrar", x + 70, y + 1, alpha(MUTED, a));
        if (NetClient.bank.isEmpty()) body(g, "Vacío. Subí un PNG, JPG, WEBP o GIF.", x + 10, y + 22, alpha(MUTED, a));
        for (int i = 0; i < COLS * ROWS; i++) {
            int n = page * COLS * ROWS + i;
            if (n >= NetClient.bank.size()) break;
            thumb(g, NetClient.bank.get(n), x + 10 + (i % COLS) * (TW + 4), y + 16 + (i / COLS) * (TH + 4), TW, TH, mx, my, a);
            if (pick.contains(NetClient.bank.get(n))) { int tx = x + 10 + (i % COLS) * (TW + 4), ty = y + 16 + (i / COLS) * (TH + 4); g.renderOutline(tx - 1, ty - 1, TW + 2, TH + 2, alpha(RED, a)); g.fill(tx, ty + TH - 3, tx + TW, ty + TH, alpha(RED, a)); }
        }
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    void thumb(GuiGraphics g, String key, int x, int y, int w, int h, int mx, int my, float a) {
        boolean hot = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, alpha(0xFF141414, a));
        float asp = Images.aspect(key), iw = w - 2, ih = h - 2;
        if (asp > iw / ih) ih = iw / asp; else iw = ih * asp;
        g.pose().pushPose();
        g.pose().translate(x + (w - iw) / 2, y + (h - ih) / 2, 0);
        Images.draw(g, key, iw, ih, 0, 1, 1, a);
        g.pose().popPose();
        g.renderOutline(x, y, w, h, alpha(hot ? TEXT : LINE, a));
    }

    /** Which image is under the mouse: 0.. on the screen's own row, 100.. in the bank, -1 none. */
    int hit(double mx, double my) {
        int x = px();
        if (idx >= 0) {
            List<String> keys = spec().keys();
            for (int i = 0; i < keys.size(); i++) { int tx = x + 10 + i * (OWN + 3); if (mx >= tx && mx < tx + OWN && my >= 60 && my < 60 + OWN) return i; }
        }
        int y = bankY() + 16;
        for (int i = 0; i < COLS * ROWS; i++) {
            int n = page * COLS * ROWS + i, tx = x + 10 + (i % COLS) * (TW + 4), ty = y + (i / COLS) * (TH + 4);
            if (n < NetClient.bank.size() && mx >= tx && mx < tx + TW && my >= ty && my < ty + TH) return 100 + n;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double rx, double ry, int b) {
        double mx = rx / k, my = ry / k;
        int h = hit(mx, my);
        if (h >= 100) {
            String key = NetClient.bank.get(h - 100);
            if (b == 0 && idx < 0 && azar) { List<String> c = chosen(); if (!c.remove(key)) c.add(key); NetClient.send("adminCfg", Map.of("k", "randKeys", "v", String.join(",", c))); }
            else if (b == 1) NetClient.send("adminBank", Map.of("media", key, "del", 1));
            else if (idx >= 0) NetClient.send("adminScreen", Map.of("idx", idx, "media", key));
            click();
            return true;
        }
        if (h >= 0) { NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "del", "media", spec().keys().get(h))); click(); return true; }
        return super.mouseClicked(mx, my, b);
    }

    @Override public boolean mouseReleased(double rx, double ry, int b) { return super.mouseReleased(rx / k, ry / k, b); }
    @Override public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    /** The screen or the bank changed on the server: show it. */
    @Override
    public void tick() {
        int h = (NetClient.screens.hashCode() * 31 + NetClient.bank.hashCode()) * 31 + NetClient.cfg.hashCode();
        if (seen != 0 && h != seen) rebuildWidgets();
        seen = h;
    }

    @Override public boolean isPauseScreen() { return false; }
}
