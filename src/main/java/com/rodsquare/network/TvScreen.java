package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Your TV: which monitor to show (each with a small picture of what it has now), your PC's sound or not, and on / off. */
final class TvScreen extends net.minecraft.client.gui.screens.Screen {
    final BlockPos pos;
    List<Gdi.Mon> mons = List.of();
    final List<ResourceLocation> thumbs = new ArrayList<>();
    int sel;
    boolean audio;
    static final int TW = 128, TH = 72;

    /** The programs playing now (MANDAR A LA TELE), found aside: {pid, name}. */
    static volatile List<Object[]> progs = List.of();

    TvScreen(BlockPos pos) {
        super(Component.literal("TELEVISIÓN"));
        this.pos = pos;
        if (com.sun.jna.Platform.isWindows()) { Thread t = new Thread(() -> progs = Wasapi.programs(), "network-tele-programas"); t.setDaemon(true); t.start(); }
        audio = TvClient.wantAudio && Tv.SVC;
        if (com.sun.jna.Platform.isWindows()) try {
            mons = Gdi.monitors();
            for (int i = 0; i < mons.size() && i < 4; i++) {   // what each monitor has right now, small
                int[] px;
                try (Gdi.Grab gr = new Gdi.Grab(mons.get(i), TW, TH)) { px = gr.grab(); }
                NativeImage im = new NativeImage(TW, TH, false);
                for (int y = 0; y < TH; y++) for (int x = 0; x < TW; x++) { int c = px[y * TW + x]; im.setPixelRGBA(x, y, 0xFF000000 | (c & 0xFF) << 16 | (c & 0xFF00) | (c >> 16 & 0xFF)); }
                ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("network", "tele/monitor" + i);
                net.minecraft.client.Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(im));
                thumbs.add(rl);
            }
        } catch (Throwable t) { NetworkMod.LOG.warn("tele, monitores: {}", t.toString()); }
        sel = Math.max(0, Math.min(TvClient.monitor, mons.size() - 1));
    }

    boolean on() { return TvClient.streaming && pos.equals(TvClient.streamPos); }
    int rows() { return Math.max(1, (thumbs.size() + 1) / 2); }
    /** Where the words and buttons go: under the monitors. */
    int cy() { return py() + 40 + rows() * (TH + 24); }
    int ph() { return cy() - py() + 152; }
    int px() { return width / 2 - 170; }
    int py() { return height / 2 - (40 + rows() * (TH + 24) + 152) / 2; }

    @Override
    protected void init() {
        int x = px(), y = py();
        for (int i = 0; i < thumbs.size(); i++) {
            int v = i;
            addRenderableWidget(new NButton(x + 12 + (i % 2) * (TW + 14), y + 40 + (i / 2) * (TH + 24) + TH + 2, TW, 14, Component.literal("PANTALLA " + (i + 1) + (mons.get(i).primary() ? " (PRINCIPAL)" : "")), b -> { sel = v; rebuildWidgets(); }, sel == v));
        }
        if (Tv.SVC) {
            addRenderableWidget(new NButton(x + 12, cy() + 24, 150, 16, ClientEvents.vt(audio ? "SONIDO DE LA PC: SÍ" : "SONIDO DE LA PC: NO"), b -> { audio = !audio; rebuildWidgets(); }, audio));
            if (audio) {   // how it sounds (for everyone): as from a TV in a room
                addRenderableWidget(new NButton(x + 12, cy() + 44, 73, 14, ClientEvents.vt(TvFx.echo ? "ECO: SÍ" : "ECO: NO"), b -> { TvFx.echo = !TvFx.echo; rebuildWidgets(); }, TvFx.echo));
                addRenderableWidget(new NButton(x + 89, cy() + 44, 73, 14, ClientEvents.vt(TvFx.bass ? "GRAVES: SÍ" : "GRAVES: NO"), b -> { TvFx.bass = !TvFx.bass; rebuildWidgets(); }, TvFx.bass));
                addRenderableWidget(new Ui.Slider(x + 12, cy() + 64, 150, "VOLUMEN", 0, 2, TvFx.gain, v -> Math.round(v * 100) + "%", v -> TvFx.gain = (float) v));
                addRenderableWidget(new NButton(x + 12, cy() + 90, 316, 16, ClientEvents.vt("AISLAR SONIDO (ESCUCHAR SOLO DESDE MINECRAFT): " + (TvClient.isolate ? "SÍ" : "NO")), b -> { TvClient.isolate = !TvClient.isolate; rebuildWidgets(); }, TvClient.isolate));
                addRenderableWidget(new NButton(x + 12, cy() + 110, 316, 16, ClientEvents.vt("MANDAR A LA TELE: " + (TvClient.sendPid > 0 ? TvClient.sendName.toUpperCase() : "NADA") + "  ›"), b -> {   // the next program playing (round to NADA)
                    List<Object[]> l = progs;
                    int at = -1;
                    for (int i = 0; i < l.size(); i++) if ((Integer) l.get(i)[0] == TvClient.sendPid) at = i;
                    if (at + 1 >= l.size()) { TvClient.sendPid = 0; TvClient.sendName = ""; }
                    else { TvClient.sendPid = (Integer) l.get(at + 1)[0]; TvClient.sendName = (String) l.get(at + 1)[1]; }
                    rebuildWidgets();
                }, TvClient.sendPid > 0));
            }
        }
        addRenderableWidget(new NButton(x + 12, cy() + 130, 316, 16, ClientEvents.vt("MODO JUEGO: " + (TvClient.game == 0 ? "NO" : TvClient.game + " JUGADORES") + "  ›"), b -> {   // NO, 2, 3, 4 players
            TvClient.game = TvClient.game == 0 ? 2 : TvClient.game >= 4 ? 0 : TvClient.game + 1;
            if (on()) NetClient.send("tvGame", java.util.Map.of("n", TvClient.game));
            rebuildWidgets();
        }, TvClient.game > 0));
        if (TvClient.game > 0) addRenderableWidget(new NButton(x + 176, cy() + 68, 152, 16, ClientEvents.vt("TECLAS PARA EL EMULADOR"), b -> minecraft.setScreen(new TvKeysScreen(this)), false));
        boolean can = com.sun.jna.Platform.isWindows() && !mons.isEmpty();
        NButton go = new NButton(x + 176, cy() + 22, 152, 20, ClientEvents.vt(on() ? "CORTAR LA TRANSMISIÓN" : "TRANSMITIR"), b -> {
            if (on()) TvClient.stop(); else if (can) { TvClient.start(pos, sel, audio); onClose(); }
            rebuildWidgets();
        }, false);
        go.primary(RED);
        go.active = can || on();
        addRenderableWidget(go);
        if (!on()) {   // what it is: shown in TVS EN VIVO
            var t = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font, x + 176, cy() + 48, 152, 16, Component.literal("título")));
            t.setMaxLength(40); t.setValue(TvClient.title); t.setHint(ClientEvents.mono("título: qué vas a ver").withColor(MUTED)); t.setResponder(v -> TvClient.title = v);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt) {
        g.fill(0, 0, width, height, 0xB0000000);
        int x = px(), y = py();
        g.fill(x, y, x + 340, y + ph(), 0xF00B0B0B);
        g.renderOutline(x, y, 340, ph(), LINE);
        g.fill(x, y, x + 340, y + 2, RED);
        label(g, "TU TELEVISIÓN", x + 12, y + 10, 1.4f, TEXT);
        if (on()) { String t = "● EN VIVO"; label(g, t, x + 328 - width(t, 1f), y + 12, 1f, RED); }
        if (!com.sun.jna.Platform.isWindows()) body(g, "Compartir la pantalla funciona en Windows.", x + 12, y + 44, MUTED);
        else if (thumbs.isEmpty()) body(g, "No se encontró ningún monitor.", x + 12, y + 44, MUTED);
        else label(g, "QUÉ PANTALLA SE VE", x + 12, y + 30, 0.8f, MUTED);
        for (int i = 0; i < thumbs.size(); i++) {
            int tx = x + 12 + (i % 2) * (TW + 14), ty = y + 40 + (i / 2) * (TH + 24);
            g.fill(tx - 1, ty - 1, tx + TW + 1, ty + TH + 1, i == sel ? RED : LINE);
            g.blit(thumbs.get(i), tx, ty, 0, 0, TW, TH, TW, TH);
        }
        body(g, "Los que estén cerca (y el staff) ven tu pantalla" + (audio ? " y escuchan tu PC." : "."), x + 12, cy() - 2, SOFT);
        body(g, "Mirá qué mostrás." + (audio ? " Se escucha hasta " + TvClient.cfg[1] + " bloques: el círculo rojo del piso." : ""), x + 12, cy() + 9, MUTED);
        super.render(g, mx, my, dt);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float dt) { }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        var tm = net.minecraft.client.Minecraft.getInstance().getTextureManager();
        for (ResourceLocation rl : thumbs) tm.release(rl);
    }
}
