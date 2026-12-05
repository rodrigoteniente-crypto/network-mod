package com.rodsquare.network;

import com.google.gson.JsonObject;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static com.rodsquare.network.Ui.*;

/** A terminal's screen: a system window with typed lines and three actions. VOLVER A NETWORK pulls you into the PC. */
public class ComputerScreen extends Screen {
    final long openedAt = Util.getMillis();
    final int num, found;
    final long key;
    final boolean fresh;
    boolean fav;
    String[] lines;

    ComputerScreen(JsonObject o) {
        super(Component.literal("TERMINAL"));
        num = NetClient.i(o, "num", 0); found = NetClient.i(o, "found", 1); key = NetClient.l(o, "key", 0);
        fresh = NetClient.b(o, "fresh"); fav = NetClient.b(o, "fav");
        lines = new String[]{
            "NETWORK OS 0.23  ·  TERMINAL #" + num,
            "> enlace con la ciudad ............ OK",
            fresh ? "> terminal nueva: guardada como spawnpoint" : "> spawnpoint registrado",
            "> terminales descubiertas: " + found,
            "> lo que llevás sigue SIN GUARDAR",
            "> guardalo en tu casa: 5 diamantes",
            "> listo_"};
    }

    int wx() { return width / 2 - ww() / 2; }
    int ww() { return Math.min(360, width - 40); }
    int wy() { return height / 2 - 90; }

    @Override
    protected void init() {
        int x = wx() + 14, y = wy() + 132, w = ww() - 28;
        addRenderableWidget(new NButton(x, y, w, 20, ClientEvents.vt("VOLVER A NETWORK"), b -> {
            NetClient.send("pcExtract", null);
            onClose();
        }, false).primary(BONE));
        addRenderableWidget(new NButton(x, y + 24, w / 2 - 2, 18, ClientEvents.vt(fav ? "★ FAVORITA" : "☆ FIJAR COMO FAVORITA"), b -> {
            NetClient.send("pcFav", java.util.Map.of("key", key));
            fav = true; rebuildWidgets();
        }, false).accent(YELLOW));
        addRenderableWidget(new NButton(x + w / 2 + 2, y + 24, w / 2 - 2, 18, ClientEvents.vt("CERRAR"), b -> onClose(), false));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis(), t = now - openedAt;
        float in = easeOut(t / 300f);
        g.fill(0, 0, width, height, alpha(0xB0070707, in));
        int x = wx(), y = wy(), w = ww(), h = 180;
        float pop = back(t / 320f);
        g.pose().pushPose();
        g.pose().translate(x + w / 2f, y + h / 2f, 0);
        g.pose().scale(0.9f + 0.1f * pop, 0.9f + 0.1f * pop, 1);
        g.pose().translate(-(x + w / 2f), -(y + h / 2f), 0);
        // window: title bar with the red square, then the CRT body
        g.fill(x, y, x + w, y + 14, alpha(0xFF1C1C1C, in));
        g.fill(x + 4, y + 4, x + 10, y + 10, RED);
        String bar = "terminal_" + num + ".exe";
        g.drawString(font, ClientEvents.vt(bar), x + 15, y + 3, alpha(SOFT, in), false);
        g.fill(x, y + 14, x + w, y + h, alpha(0xFF050505, in));
        g.renderOutline(x, y, w, h, alpha(LINE, in));
        // typed lines
        int chars = (int) Math.max(0, (t - 150) / 14);
        int ly = y + 22;
        for (int i = 0; i < lines.length && chars > 0; i++) {
            String s = lines[i];
            String shown = s.substring(0, Math.min(s.length(), chars));
            int c = i == 0 ? TEXT : s.contains("SIN GUARDAR") ? RED : s.contains("nueva") ? YELLOW : BONE;
            g.drawString(font, i == 0 ? ClientEvents.vt(shown) : ClientEvents.mono(shown), x + 14, ly, alpha(c, in), false);
            chars -= s.length();
            ly += i == 0 ? 16 : 13;
        }
        if ((now / 450) % 2 == 0) g.fill(x + 14, ly, x + 20, ly + 8, alpha(BONE, in));
        // CRT: scanlines and a slow bright band rolling down
        for (int sy = y + 14; sy < y + h; sy += 2) g.fill(x, sy, x + w, sy + 1, 0x18000000);
        int band = y + 14 + (int) ((now / 18) % (h - 14));
        g.fill(x, band, x + w, Math.min(y + h, band + 6), 0x0CF4F4F2);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
