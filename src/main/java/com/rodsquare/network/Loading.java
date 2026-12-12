package com.rodsquare.network;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Loading screens from the design: grain black, the logo, the pozo mark pulsing in the context colour, a big VT323
 * title (ENTRANDO AL POZO, REGRESANDO A NETWORK, GUARDANDO, GENERANDO MUNDO, ENTRANDO A PVP), a 2 px progress
 * rule and a real tip. Also drawn over vanilla's own loading screens so every wait looks the same.
 */
public final class Loading {
    static long at;
    static int ms = 2200, accent = Ui.BONE;
    static String title = "", sub, tip = "";

    static final String[] POZO = {
        "Todo lo que juntás en el exterior está SIN GUARDAR hasta que lo guardes en tu casa.",
        "Las terminales pitan más rápido y más agudo cuanto más cerca estás.",
        "Cada terminal que descubrís queda como spawnpoint para tu próxima expedición.",
        "Desde una terminal descubierta podés volver a NETWORK sin morir.",
        "Los diamantes son mucho más escasos que en vanilla: bajá profundo.",
        "Si morís en el exterior, lo que no guardaste queda tirado donde caíste."};
    static final String[] CASA = {
        "Para guardar, parate dentro de tu casa.",
        "Cada lote arranca en 8×8 y crece a 12×12 y a 16×16: 8 y 16 diamantes guardados.",
        "Podés sumar todos los lotes que quieras, pegados o aparte: cada uno cuesta 10 diamantes.",
        "Un lote se puede vender: vuelve la cuarta parte de lo que costó y lo construido queda.",
        "En la ciudad, [M] abre el mapa: doble click en un lote libre y ahí va tu casa (10 diamantes).",
        "La casa más grande de la ciudad lleva una estrella en el mapa.",
        "Lo guardado vuelve con vos aunque mueras."};
    static final String[] VUELTA = {
        "Lo que traés del exterior sigue sin guardar hasta que lo guardes en tu casa.",
        "Tu progreso suma cada vez que guardás un viaje.",
        "Para volver a bajar, subite al ascensor del centro de la ciudad: elegís en qué terminal salir.",
        "Al morir volvés a tu habitación: la PC te lleva de nuevo a la ciudad."};
    static final String[] PVP = {
        "Las arenas de PVP se están construyendo: la puerta roja de la plaza te avisa cuando abran."};

    static String[] tips(String t) {
        if (t.contains("EXTERIOR") || t.contains("POZO") || t.contains("MUNDO")) return POZO;
        if (t.contains("BOTÍN") || t.contains("PARCELA") || t.contains("CASA")) return CASA;
        if (t.contains("PVP")) return PVP;
        return VUELTA;
    }

    static void start(String t, int color, int duration, String subtitle) {
        at = Util.getMillis(); title = t; accent = color; ms = duration; sub = subtitle;
        String[] ts = tips(t);
        tip = ts[(int) ((at / 997) % ts.length)];
    }

    static boolean recent(long now) { return now - at < 2500; }

    /** On a dimension change without an explicit loading screen, name where we arrived. */
    static void auto(Minecraft mc, long now) {
        if (recent(now)) return;
        var d = mc.level.dimension();
        if (d == Lobby.WORLD) start("TU HABITACIÓN", Ui.BONE, 1800, null);
        else if (d == Plots.WORLD) return;   // the city has its own arrival (bars and its name)
        else start("SALIENDO AL EXTERIOR", Ui.BONE, 2300, null);
    }

    static ResourceLocation grainTex;

    /** Film grain tile, generated once. */
    static void grain(GuiGraphics g, int w, int h, float alpha) {
        if (grainTex == null) {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, 128, 128, false);
            java.util.Random r = new java.util.Random(7);
            for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) { int v = 90 + r.nextInt(120); img.setPixelRGBA(x, y, (r.nextInt(26) << 24) | v << 16 | v << 8 | v); }
            grainTex = ResourceLocation.fromNamespaceAndPath("network", "grain");
            Minecraft.getInstance().getTextureManager().register(grainTex, new DynamicTexture(img));
        }
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, alpha);
        int ox = (int) (Util.getMillis() / 60 % 128), oy = ox / 2;   // the grain crawls a little, like film
        DeckScreen.scissor(g, 0, 0, w, h);
        for (int y = -oy; y < h; y += 128) for (int x = -ox; x < w; x += 128) g.blit(grainTex, x, y, 0, 0, 128, 128, 128, 128);
        DeckScreen.unscissor(g);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }

    /** The pozo mark: three nested squares and a core. */
    static void pozo(GuiGraphics g, int cx, int cy, int size, int line, int core, float pulse) {
        for (int i = 0; i < 3; i++) { int r = size / 2 - i * (size / 7); g.renderOutline(cx - r, cy - r, r * 2, r * 2, line); }
        int c = Math.max(2, Math.round(size / 9f * (0.8f + 0.4f * pulse)));
        g.fill(cx - c, cy - c, cx + c, cy + c, core);
    }

    static void draw(GuiGraphics g, Minecraft mc, long now) {
        if (at == 0) return;
        long t = now - at;
        if (t > ms + 450) return;
        float a = t < ms ? 1 : 1 - Ui.easeOut((t - ms) / 450f);
        float prog = Math.min(1, t / (float) Math.max(1, ms - 300));
        screen(g, mc, title, accent, Ui.easeOut(prog), sub, tip, a, now);
    }

    static void screen(GuiGraphics g, Minecraft mc, String title, int accent, float prog, String sub, String tip, float a, long now) {
        int W = g.guiWidth(), H = g.guiHeight(), cx = W / 2, cy = H / 2 - 18;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(0, 0, W, H, Ui.alpha(0xFF070707, a));
        grain(g, W, H, 0.6f * a);
        // logo, top left, and the three colours
        int lw = Math.max(60, Math.min(150, W / 6)), lh = Math.round(lw * 170f / 600f);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, a);
        g.blit(ClientEvents.LOGO, 16, 14, lw, lh, 0, 0, 600, 170, 600, 170);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 240.0);
        pozo(g, cx, cy - 34, 34, Ui.alpha(0xFFF4F4F2, a * 0.85f), Ui.alpha(accent, a), pulse);
        // a scan line crossing the mark
        int sy = cy - 51 + (int) ((now / 12) % 34);
        g.fill(cx - 17, sy, cx + 17, sy + 1, Ui.alpha(accent, a * 0.35f));
        String dots = ".".repeat((int) (now / 400 % 4));
        center(g, mc, ClientEvents.vt(title + dots), cx - mc.font.width(ClientEvents.vt(title)) * 2.4f / 2, cy, 2.4f, Ui.alpha(0xFFF4F4F2, a));
        if (sub != null) center(g, mc, ClientEvents.mono(sub), cx - mc.font.width(ClientEvents.mono(sub)) / 2f, cy + 26, 1f, Ui.alpha(0xFFC9C9C4, a));
        int bw = Math.min(260, W / 2), by = cy + (sub != null ? 42 : 32);
        g.fill(cx - bw / 2, by, cx + bw / 2, by + 2, Ui.alpha(0xFF2E2E2E, a));
        if (prog < 0) {   // no real progress to show (connecting): a segment sweeps back and forth
            float f = (float) (0.5 + 0.5 * Math.sin(now / 350.0));
            int seg = bw / 4, sx = cx - bw / 2 + Math.round((bw - seg) * f);
            g.fill(sx, by, sx + seg, by + 2, Ui.alpha(accent, a));
        } else {
            g.fill(cx - bw / 2, by, cx - bw / 2 + Math.round(bw * prog), by + 2, Ui.alpha(accent, a));
            String pct = Math.round(prog * 100) + "%";
            g.drawString(mc.font, ClientEvents.vt(pct), cx + bw / 2 - mc.font.width(ClientEvents.vt(pct)), by + 6, Ui.alpha(0xFF9A9A96, a), false);
        }
        if (tip != null && !tip.isEmpty()) {
            Component c = ClientEvents.vt("CONSEJO · " + tip.toUpperCase());
            int tw = mc.font.width(c);
            float sc = tw > W - 40 ? (W - 40f) / tw : 1;
            center(g, mc, c, cx - tw * sc / 2, H - 34, sc, Ui.alpha(0xFFC9C9C4, a));
        }
        g.pose().popPose();
    }

    static void center(GuiGraphics g, Minecraft mc, Component c, float x, float y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(mc.font, c, 0, 0, color, false);
        g.pose().popPose();
    }

    static Object overlayScreen;
    static long overlayAt;

    /** Over vanilla's connect / terrain / world-generation screens. */
    static void overlay(GuiGraphics g, net.minecraft.client.gui.screens.Screen s, int mx, int my, float pt) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        String t; int c = Ui.BONE;
        if (s instanceof net.minecraft.client.gui.screens.ConnectScreen) t = "CONECTANDO A NETWORK";
        else if (s instanceof net.minecraft.client.gui.screens.LevelLoadingScreen) t = "GENERANDO MUNDO";
        else if (recent(now)) { t = title; c = accent; }
        else t = "CARGANDO";
        if (s != overlayScreen) { overlayScreen = s; overlayAt = now; }
        float prog = 1 - (float) Math.exp(-(now - overlayAt) / 2500.0);
        boolean connecting = s instanceof net.minecraft.client.gui.screens.ConnectScreen;
        String sub = connecting ? "verificando tu cuenta con Mojang · " + (now - overlayAt) / 1000 + " s" : null;
        screen(g, mc, t, c, connecting ? -1 : Math.max(0.05f, Math.min(0.95f, prog)), sub, tips(t)[(int) (now / 6000 % tips(t).length)], 1, now);
        // vanilla's own buttons (CANCELAR) stay usable and visible on top
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        for (var w : s.children()) {
            if (w instanceof net.minecraft.client.gui.components.AbstractWidget aw) aw.setPosition(g.guiWidth() / 2 - aw.getWidth() / 2, g.guiHeight() / 2 - 18 + 64);   // under the rule, not over it
            if (w instanceof net.minecraft.client.gui.components.Renderable r) r.render(g, mx, my, pt);
        }
        g.pose().popPose();
    }
}
