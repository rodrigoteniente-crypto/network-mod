package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

import static com.rodsquare.network.Ui.*;

/**
 * Title screen in two beats: "RODSQUARE.ONLINE PRESENTA:" alone, then NETWORK lands, then ENTRAR, OPCIONES and SALIR.
 * A click or a key skips straight to the end; coming back later (after leaving the server) it's short.
 */
public class TitleScreen2 extends Screen {
    static final String ADDRESS = "gs-03.baires.host:25720";
    static boolean played;
    long start = Util.getMillis();
    boolean skipped;

    TitleScreen2() { super(Component.literal("NETWORK")); if (played) start -= 5200; played = true; }

    long t() { return skipped ? 99999 : Util.getMillis() - start; }

    void connect() {
        ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(ADDRESS), new ServerData("NETWORK", ADDRESS, ServerData.Type.OTHER), false, null);
    }

    int logoW() { return Math.max(140, Math.min(Math.min(380, width - 60), Math.round((height - 120) * Brand.NW / (float) Brand.NH))); }
    int logoY() { return Math.max(10, (height - (Math.round(logoW() * Brand.NH / (float) Brand.NW) + 96)) / 2); }

    static boolean prepared;

    /** Once per launch: no narrator (nor its hotkey); and, the first time ever, Spanish (Argentina). */
    void prepare() {
        if (prepared) return;
        prepared = true;
        minecraft.options.narrator().set(net.minecraft.client.NarratorStatus.OFF);
        minecraft.options.narratorHotkey().set(false);
        if (!Settings.langSet) {
            Settings.langSet = true; Settings.save();
            if (!"es_ar".equals(minecraft.options.languageCode)) { minecraft.options.languageCode = "es_ar"; minecraft.getLanguageManager().setSelected("es_ar"); minecraft.reloadResourcePacks(); }
        }
        minecraft.options.save();
    }

    @Override
    protected void init() {
        prepare();
        int lh = Math.round(logoW() * Brand.NH / (float) Brand.NW), cw = Math.min(260, width - 40), x = width / 2 - cw / 2, y = logoY() + lh + 22;
        addRenderableWidget(new NButton(x, y, cw, 26, ClientEvents.vt("ENTRAR"), b -> connect(), false).primary(RED));
        addRenderableWidget(new NButton(x, y + 32, cw / 2 - 2, 18, ClientEvents.vt("OPCIONES"), b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)), false));
        addRenderableWidget(new NButton(x + cw / 2 + 2, y + 32, cw / 2 - 2, 18, ClientEvents.vt("SALIR"), b -> minecraft.stop(), false));
        // (no way back to the game's own title, no address, no channel: asked)
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long t = t();
        g.fill(0, 0, width, height, 0xFF050505);   // black and grain only: no Minecraft landscape behind
        Loading.grain(g, width, height, 0.55f);
        g.fillGradient(0, 0, width, height / 3, 0xC0070707, 0);
        g.fillGradient(0, height * 2 / 3, width, height, 0, 0xE0070707);
        // beat one: the presenta line alone
        float pIn = ClientEvents.smooth((t - 300) / 900f), pOut = 1 - ClientEvents.smooth((t - 2300) / 600f);
        float sc = Math.max(1.2f, width / 300f);
        Brand.presenta(g, width / 2f, height / 2f - 6 * sc, sc, pIn * pOut, (1 - pOut) * 3);
        // beat two: NETWORK
        float n = ClientEvents.smooth((t - 2900) / 900f);
        float lw = logoW() * (1.05f - 0.05f * easeOut((t - 2900) / 1200f));
        float logoY = logoY() + (1 - n) * 8;
        Brand.network(g, width / 2f, logoY, lw, n, Math.max(0, 1 - (t - 2900) / 700f));
        Brand.presenta(g, width / 2f, logoY - 14 * Math.max(1, sc * 0.45f), Math.max(1, sc * 0.45f), n, 0);   // and it stays, small, over the name
        // beat three: the buttons
        float b = easeOut((t - 3700) / 600f);
        for (var w : children()) if (w instanceof net.minecraft.client.gui.components.AbstractWidget aw) { aw.setAlpha(b); aw.active = b > 0.6f; }
        if (b > 0.01f) {
            g.pose().pushPose();
            g.pose().translate(0, (1 - b) * 8, 0);
            super.render(g, mx, my, pt);
            g.pose().popPose();
            String ver = net.neoforged.fml.ModList.get().getModContainerById("network").map(c -> c.getModInfo().getVersion().toString()).orElse("");
            body(g, "NETWORK " + ver, 8, height - 18, alpha(MUTED, b));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (t() < 3900) { skipped = true; return true; }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (t() < 3900) { skipped = true; return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
