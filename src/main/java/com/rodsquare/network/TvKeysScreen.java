package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** MODO JUEGO, for the one showing: the keys each seated player's joystick becomes, to set once in the emulator (player 2, 3 and 4). */
final class TvKeysScreen extends net.minecraft.client.gui.screens.Screen {
    final net.minecraft.client.gui.screens.Screen back;
    TvKeysScreen(net.minecraft.client.gui.screens.Screen back) { super(Component.literal("TECLAS")); this.back = back; }

    @Override
    protected void init() { addRenderableWidget(new NButton(width / 2 - 60, height - 28, 120, 18, ClientEvents.vt("VOLVER"), b -> minecraft.setScreen(back), false)); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt) {
        g.fill(0, 0, width, height, 0xF0080808);
        label(g, "MODO JUEGO · TECLAS PARA EL EMULADOR", 12, 10, 1.3f, TEXT);
        body(g, "En el emulador (PCSX2), poné a cada jugador estas teclas una vez. Vos jugás con tu joystick como jugador 1.", 12, 26, MUTED);
        body(g, "Mientras juegan, dejá el emulador al frente: con Minecraft al frente no se aprieta nada.", 12, 37, MUTED);
        int cw = Math.max(120, (width - 24) / 4);
        label(g, "BOTÓN", 12, 54, 0.9f, SOFT);
        for (int s = 0; s < 3; s++) label(g, "JUGADOR " + (s + 2), 12 + cw * (s + 1), 54, 0.9f, YELLOW);
        for (int b = 0; b < TvPadIn.PAD.length; b++) {
            int y = 66 + b * 10;
            body(g, TvPadIn.PAD[b], 12, y, TEXT);
            for (int s = 0; s < 3; s++) body(g, TvPadIn.KEY[s][b], 12 + cw * (s + 1), y, SOFT);
        }
        super.render(g, mx, my, dt);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float dt) { }
    @Override
    public boolean isPauseScreen() { return false; }
}
