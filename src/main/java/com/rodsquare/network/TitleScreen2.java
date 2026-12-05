package com.rodsquare.network;

import com.mojang.blaze3d.systems.RenderSystem;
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
 * The NETWORK title screen, like the launcher artboard: blurred world behind, the logo, a red JUGAR EN NETWORK,
 * three ways in (EL POZO, PARCELAS, AMIGOS: you connect and land there), OPCIONES, SALIR, and the classic menu.
 */
public class TitleScreen2 extends Screen {
    static final String ADDRESS = "gs-03.baires.host:25720";
    /** What to do once in: "pozo", "parcelas", "amigos" or null. Run after the arrival animation. */
    static String intent;
    final long openedAt = Util.getMillis();

    TitleScreen2() { super(Component.literal("NETWORK")); }

    void connect(String then) {
        intent = then;
        ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(ADDRESS), new ServerData("NETWORK", ADDRESS, ServerData.Type.OTHER), false, null);
    }

    int logoW, logoH, top;

    @Override
    protected void init() {
        // logo and buttons as one block, sized to fit any GUI scale
        logoW = Math.max(120, Math.min(Math.min(360, width - 60), Math.round((height - 110) * 600f / 170f)));
        logoH = Math.round(logoW * 170f / 600f);
        top = Math.max(6, (height - (logoH + 100)) / 2);
        int cw = Math.min(320, width - 40), x = width / 2 - cw / 2, y = top + logoH + 16;
        addRenderableWidget(new NButton(x, y, cw, 24, ClientEvents.vt("JUGAR EN NETWORK"), b -> connect(null), false).primary(RED));
        int third = (cw - 8) / 3;
        String[] ways = {"EL POZO", "PARCELAS", "AMIGOS"};
        String[] keys = {"pozo", "parcelas", "amigos"};
        int[] colors = {BONE, YELLOW, CYAN};
        for (int i = 0; i < 3; i++) {
            String k = keys[i];
            addRenderableWidget(new NButton(x + i * (third + 4), y + 30, third, 20, ClientEvents.vt(ways[i]), b -> connect(k), false).accent(colors[i]));
        }
        addRenderableWidget(new NButton(x, y + 56, cw / 2 - 2, 18, ClientEvents.vt("OPCIONES"), b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)), false));
        addRenderableWidget(new NButton(x + cw / 2 + 2, y + 56, cw / 2 - 2, 18, ClientEvents.vt("SALIR"), b -> minecraft.stop(), false));
        addRenderableWidget(new NButton(width - 98, height - 22, 90, 14, ClientEvents.vt("MENÚ CLÁSICO"), b -> minecraft.setScreen(new net.minecraft.client.gui.screens.TitleScreen()), false));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long now = Util.getMillis();
        renderPanorama(g, pt);
        renderBlurredBackground(pt);
        float in = easeOut((now - openedAt) / 900f);
        g.fill(0, 0, width, height, 0xB0070707);
        Loading.grain(g, width, height, 0.55f);
        // vignette bands
        g.fillGradient(0, 0, width, height / 3, 0xC0070707, 0);
        g.fillGradient(0, height * 2 / 3, width, height, 0, 0xE0070707);
        int lw = logoW, lh = logoH;
        float rise = (1 - in) * 10;
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, in);
        g.pose().pushPose();
        g.pose().translate(0, rise, 0);
        g.blit(ClientEvents.LOGO, width / 2 - lw / 2, top, lw, lh, 0, 0, 600, 170, 600, 170);
        g.pose().popPose();
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        // the three colours under the logo, pulsing slowly
        int[] three = {BONE, RED, YELLOW};
        for (int i = 0; i < 3; i++) {
            float p = 0.6f + 0.4f * (float) Math.sin(now / 700.0 + i * 1.3);
            g.fill(width / 2 - 25 + i * 18, top + lh + 5, width / 2 - 25 + i * 18 + 14, top + lh + 8, alpha(three[i], p * in));
        }
        super.render(g, mx, my, pt);
        body(g, "NETWORK 0.23  ·  " + ADDRESS, 8, height - 18, MUTED);
        String kick = "kick.com/rodsquare";
        g.drawString(font, ClientEvents.vt(kick), 8, height - 30, GREEN, false);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
