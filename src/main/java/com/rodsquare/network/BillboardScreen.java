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
    static final int PW = 296, TW = 42, TH = 30, COLS = 6, OWN = 26, PV = 84;
    final int idx;
    float k = 1;
    int page, seen;
    final long openedAt = Util.getMillis();
    /** The image of this screen being framed in the preview, and the frame while it is dragged. */
    static String sel = "";
    float[] crop;
    boolean dragging;

    BillboardScreen(int idx) { super(Component.literal("CARTEL")); this.idx = idx; }

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "…" : s; }
    CityPlan.Spec spec() { return CityPlan.Spec.parse(NetClient.screens.get(Integer.toString(idx))); }
    int px() { return width - PW - 12; }
    int rows() { return idx >= 0 ? 2 : 4; }
    int bankY() { return idx >= 0 ? 228 : 76; }
    /** The bank's second page: the images that every screen of the city shows at random while it is on. */
    static boolean azar;
    static List<String> chosen() { String v = NetClient.cfg.getOrDefault("randKeys", ""); return v.isEmpty() ? new java.util.ArrayList<>() : new java.util.ArrayList<>(List.of(v.split(","))); }
    static boolean azarOn() { return "on".equals(NetClient.cfg.get("randAll")); }
    CityPlan.Screen screen() { return idx >= 0 && idx < CityPlan.SCREENS.size() ? CityPlan.SCREENS.get(idx) : null; }
    /** The preview box: {x, y, w, h}. */
    int[] pv() { return new int[]{px() + 10, 142, PW - 20, PV}; }

    NButton b(int x, int y, int w, String t, boolean on, Runnable r) { return addRenderableWidget(new NButton(x, y, w, 16, ClientEvents.vt(t), b -> r.run(), on)); }

    @Override
    protected void init() {
        int realW = minecraft.getWindow().getGuiScaledWidth(), realH = minecraft.getWindow().getGuiScaledHeight();
        k = Math.min(3f, Math.min(realW / 600f, realH / 330f));
        width = Math.round(realW / k); height = Math.round(realH / k);
        int x = px();
        if (idx >= 0) {
            CityPlan.Spec sp = spec();
            if (!sp.keys().contains(sel)) sel = sp.keys().isEmpty() ? "" : sp.keys().get(0);
            crop = sel.isEmpty() ? null : sp.crop().get(sel);
            b(x + 10, 88, 112, "EFECTO: " + CityPlan.FX[sp.fx()], false, () -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "fx"))).accent(BONE);
            b(x + 126, 88, 54, "CHAT", sp.chat(), () -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "chat"))).accent(RED);
            b(x + 184, 88, 54, "AZAR", sp.rand(), () -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "rand"))).accent(RED);
            b(x + 242, 88, 44, "VACIAR", false, () -> NetClient.send("adminScreen", Map.of("idx", idx, "media", ""))).active = NetClient.screens.containsKey(Integer.toString(idx));
            b(x + 10, 108, 66, "ENTERA", sp.fit() == 0, () -> { if (sp.fit() != 0) NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "fit")); }).accent(BONE);
            b(x + 78, 108, 66, "RELLENAR", sp.fit() == 1, () -> { if (sp.fit() != 1) NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "fit")); }).accent(BONE);
            b(x + 160, 108, 60, "IR AL CARTEL", false, () -> { NetClient.send("adminGo", Map.of("idx", idx)); onClose(); });
            b(x + 222, 108, 64, "+ CREAR CARTEL", false, this::create).accent(RED);
            if (!sel.isEmpty()) {
                int[] r = pv();
                b(r[0], r[1] + r[3] + 4, 66, "CENTRAR", false, () -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "crop", "media", sel, "reset", 1)));
                b(r[0] + 70, r[1] + r[3] + 4, 66, "QUITAR", false, () -> NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "del", "media", sel))).accent(MUTED);
            }
        } else {
            b(x + 10, 50, 60, "BANCO", !azar, () -> { azar = false; rebuildWidgets(); });
            b(x + 74, 50, 86, "AZAR TOTAL", azar, () -> { azar = true; rebuildWidgets(); });
            if (azar) b(x + PW - 96, 50, 86, azarOn() ? "ENCENDIDO" : "APAGADO", azarOn(), () -> NetClient.send("adminCfg", Map.of("k", "randAll", "v", azarOn() ? "off" : "on"))).accent(RED);
            else b(x + PW - 106, 50, 96, "+ CREAR CARTEL", false, this::create).accent(RED);
        }
        int by = bankY() + 16 + rows() * (TH + 4) + 2;
        addRenderableWidget(new NButton(x + 10, by, 120, 18, ClientEvents.vt("SUBIR AL BANCO"), b -> upload(), false).primary(RED));
        int per = COLS * rows(), pages = Math.max(1, (NetClient.bank.size() + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        NButton prev = addRenderableWidget(new NButton(x + PW - 66, by, 26, 18, ClientEvents.vt("<"), b -> { page--; rebuildWidgets(); }, false));
        NButton next = addRenderableWidget(new NButton(x + PW - 36, by, 26, 18, ClientEvents.vt(">"), b -> { page++; rebuildWidgets(); }, false));
        prev.active = page > 0;
        next.active = page < pages - 1;
        addRenderableWidget(new NButton(x + PW - 62, 24, 52, 16, ClientEvents.vt("CERRAR"), b -> onClose(), false));
    }

    /** The edit mode: you look at a wall, [G] on one corner and [G] on the other, and there is a new screen. */
    void create() {
        LobbyFx.edit = true;
        onClose();
        NetworkMod.toasts.add(new NetworkMod.Toast(0xFF1F3D, "CREAR CARTEL", "MIRÁ UNA ESQUINA Y APRETÁ G|Después la esquina opuesta y G otra vez. H cancela, V vuela por las paredes, L abre la lista."));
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

    /** In the preview: the whole image, and over it the part the screen shows. {image x, y, w, h, frame x, y, w, h} */
    float[] frame() {
        CityPlan.Screen sc = screen();
        int[] r = pv();
        float asp = Images.aspect(sel), iw = r[2] - 4, ih = r[3] - 4;
        if (asp > iw / ih) ih = iw / asp; else iw = ih * asp;
        float ix = r[0] + (r[2] - iw) / 2, iy = r[1] + (r[3] - ih) / 2;
        if (sc == null) return new float[]{ix, iy, iw, ih, ix, iy, iw, ih};
        CityPlan.Spec sp = spec();
        float sa = (sc.w() - 0.4f) / (sc.h() - 0.4f);
        if (crop == null && sp.fit() == 0) {   // whole image: it is all shown, with bars on the screen
            return new float[]{ix, iy, iw, ih, ix, iy, iw, ih};
        }
        float z = crop == null ? 1 : crop[2], ww = Math.min(1, sa / asp) / z, hh = Math.min(1, asp / sa) / z;
        float cx = crop == null ? 0.5f : Math.max(ww / 2, Math.min(1 - ww / 2, crop[0])), cy = crop == null ? 0.5f : Math.max(hh / 2, Math.min(1 - hh / 2, crop[1]));
        return new float[]{ix, iy, iw, ih, ix + (cx - ww / 2) * iw, iy + (cy - hh / 2) * ih, ww * iw, hh * ih};
    }

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float pt) {
        int mx = Math.round(rmx / k), my = Math.round(rmy / k);
        float a = easeOut((Util.getMillis() - openedAt) / 220f);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        int x = px(), bottom = bankY() + 16 + rows() * (TH + 4) + 26;
        g.fill(x, 18, x + PW, bottom, alpha(0xFF070707, 0.93f * a));
        g.renderOutline(x, 18, PW, bottom - 18, alpha(LINE, a));
        g.fill(x, 18, x + 2, bottom, alpha(RED, a));
        String title = idx < 0 ? "BANCO DE IMÁGENES" : String.format("CARTEL %02d · %s", idx, cut(CityPlan.name(idx), 22));
        label(g, title, x + 10, 26, 1.3f, alpha(TEXT, a));
        if (idx >= 0) {
            CityPlan.Spec sp = spec();
            List<String> keys = sp.keys();
            CityPlan.Screen sc = screen();
            body(g, (keys.isEmpty() ? "Sin imágenes: muestra su animación." : "Se turnan cada 8 s. Click: ajustar.") + (sc == null ? "" : "  " + sc.w() + "×" + sc.h()), x + 10, 44, alpha(MUTED, a));
            for (int i = 0; i < keys.size(); i++) {
                int tx = x + 10 + i * (OWN + 3);
                thumb(g, keys.get(i), tx, 56, OWN, OWN, mx, my, a);
                if (keys.get(i).equals(sel)) { g.renderOutline(tx - 1, 55, OWN + 2, OWN + 2, alpha(RED, a)); g.fill(tx, 56 + OWN - 2, tx + OWN, 56 + OWN, alpha(RED, a)); }
            }
            // the preview: what the screen shows of the chosen image
            int[] r = pv();
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], alpha(0xFF101010, a));
            g.renderOutline(r[0], r[1], r[2], r[3], alpha(LINE, a));
            label(g, "QUÉ SE VE", r[0], r[1] - 10, 0.8f, alpha(MUTED, a));
            if (sel.isEmpty()) body(g, "Elegí una imagen del banco para este cartel.", r[0] + 8, r[1] + r[3] / 2 - 4, alpha(MUTED, a));
            else {
                float[] f = frame();
                g.pose().pushPose(); g.pose().translate(f[0], f[1], 0);
                Images.draw(g, sel, f[2], f[3], 0, 1, 1, 0.35f * a);   // the whole image, dim
                g.pose().popPose();
                g.enableScissor(Math.round(f[4] * k), Math.round(f[5] * k), Math.round((f[4] + f[6]) * k), Math.round((f[5] + f[7]) * k));
                g.pose().pushPose(); g.pose().translate(f[0], f[1], 0);
                Images.draw(g, sel, f[2], f[3], 0, 1, 1, a);   // and bright, the part on the screen
                g.pose().popPose();
                g.disableScissor();
                g.renderOutline(Math.round(f[4]), Math.round(f[5]), Math.round(f[6]), Math.round(f[7]), alpha(RED, a));
                boolean whole = crop == null && sp.fit() == 0;
                body(g, whole ? "ENTERA: se ve toda, con bordes" : "arrastrá: mover · rueda: zoom", r[0] + 140, r[1] + r[3] + 8, alpha(MUTED, a));
            }
        } else body(g, azar ? "Click: elegir. Encendido, TODOS los carteles muestran estas al azar." : "Subí acá y elegí después en cada cartel.", x + 10, 40, alpha(MUTED, a));
        List<String> pick = idx < 0 && azar ? chosen() : List.of();
        int y = bankY();
        label(g, "BANCO · " + NetClient.bank.size(), x + 10, y, 1f, alpha(SOFT, a));
        body(g, idx >= 0 ? "click: al cartel · derecho: borrar" : "click derecho: borrar", x + 76, y + 1, alpha(MUTED, a));
        if (NetClient.bank.isEmpty()) body(g, "Vacío. Subí un PNG, JPG, WEBP o GIF.", x + 10, y + 22, alpha(MUTED, a));
        int per = COLS * rows();
        for (int i = 0; i < per; i++) {
            int n = page * per + i;
            if (n >= NetClient.bank.size()) break;
            int tx = x + 10 + (i % COLS) * (TW + 4), ty = y + 16 + (i / COLS) * (TH + 4);
            thumb(g, NetClient.bank.get(n), tx, ty, TW, TH, mx, my, a);
            if (pick.contains(NetClient.bank.get(n))) { g.renderOutline(tx - 1, ty - 1, TW + 2, TH + 2, alpha(RED, a)); g.fill(tx, ty + TH - 3, tx + TW, ty + TH, alpha(RED, a)); }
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
            for (int i = 0; i < keys.size(); i++) { int tx = x + 10 + i * (OWN + 3); if (mx >= tx && mx < tx + OWN && my >= 56 && my < 56 + OWN) return i; }
        }
        int y = bankY() + 16, per = COLS * rows();
        for (int i = 0; i < per; i++) {
            int n = page * per + i, tx = x + 10 + (i % COLS) * (TW + 4), ty = y + (i / COLS) * (TH + 4);
            if (n < NetClient.bank.size() && mx >= tx && mx < tx + TW && my >= ty && my < ty + TH) return 100 + n;
        }
        return -1;
    }
    boolean overPv(double mx, double my) { int[] r = pv(); return idx >= 0 && !sel.isEmpty() && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]; }

    @Override
    public boolean mouseClicked(double rx, double ry, int b) {
        double mx = rx / k, my = ry / k;
        int h = hit(mx, my);
        if (h >= 100) {
            String key = NetClient.bank.get(h - 100);
            if (b == 0 && idx < 0 && azar) { List<String> c = chosen(); if (!c.remove(key)) c.add(key); NetClient.send("adminCfg", Map.of("k", "randKeys", "v", String.join(",", c))); }
            else if (b == 1) NetClient.send("adminBank", Map.of("media", key, "del", 1));
            else if (idx >= 0) { NetClient.send("adminScreen", Map.of("idx", idx, "media", key)); sel = key; }
            click();
            return true;
        }
        if (h >= 0) {   // one of this screen's: framed in the preview (right click takes it off)
            String key = spec().keys().get(h);
            if (b == 1) NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "del", "media", key));
            else { sel = key; rebuildWidgets(); }
            click();
            return true;
        }
        if (b == 0 && overPv(mx, my)) {
            if (crop == null) crop = new float[]{0.5f, 0.5f, 1};
            dragging = true;
            return true;
        }
        return super.mouseClicked(mx, my, b);
    }

    @Override
    public boolean mouseDragged(double rx, double ry, int b, double dx, double dy) {
        if (dragging && crop != null) {
            float[] f = frame();
            crop[0] = Math.max(0, Math.min(1, crop[0] + (float) (dx / k / f[2])));
            crop[1] = Math.max(0, Math.min(1, crop[1] + (float) (dy / k / f[3])));
            return true;
        }
        return super.mouseDragged(rx / k, ry / k, b, dx / k, dy / k);
    }

    @Override
    public boolean mouseScrolled(double rx, double ry, double sx, double sy) {
        if (overPv(rx / k, ry / k)) {
            if (crop == null) crop = new float[]{0.5f, 0.5f, 1};
            crop[2] = Math.max(1, Math.min(8, crop[2] * (sy > 0 ? 1.1f : 1 / 1.1f)));
            send();
            return true;
        }
        return super.mouseScrolled(rx / k, ry / k, sx, sy);
    }

    void send() { if (crop != null && !sel.isEmpty()) NetClient.send("adminScreenOpt", Map.of("idx", idx, "k", "crop", "media", sel, "cx", crop[0], "cy", crop[1], "z", crop[2])); }

    @Override public boolean mouseReleased(double rx, double ry, int b) { if (dragging) { dragging = false; send(); return true; } return super.mouseReleased(rx / k, ry / k, b); }
    @Override public void mouseMoved(double rx, double ry) { super.mouseMoved(rx / k, ry / k); }

    /** The screen or the bank changed on the server: show it. */
    @Override
    public void tick() {
        int h = (NetClient.screens.hashCode() * 31 + NetClient.bank.hashCode()) * 31 + NetClient.cfg.hashCode();
        if (seen != 0 && h != seen && !dragging) rebuildWidgets();
        seen = h;
    }

    @Override public boolean isPauseScreen() { return false; }
}
