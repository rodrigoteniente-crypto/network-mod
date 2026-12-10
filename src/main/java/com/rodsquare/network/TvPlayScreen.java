package com.rodsquare.network;

import static com.rodsquare.network.Ui.*;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

/**
 * MODO JUEGO, seated: the one showing's screen as big as yours (no TV in the way), and your joystick sent as it changes
 * (read every frame, not every tick). ESC: you stand up.
 */
final class TvPlayScreen extends net.minecraft.client.gui.screens.Screen {
    final BlockPos tv;
    final int seat;
    int sent = -1;
    long sentAt;
    final GLFWGamepadState gp = GLFWGamepadState.create();

    TvPlayScreen(BlockPos tv, int seat) { super(Component.literal("MODO JUEGO")); this.tv = tv; this.seat = seat; }

    /** Your joystick as the 20 bits of TvPadIn.PAD (the first one connected that the game knows as a gamepad). */
    int bits() {
        for (int j = GLFW.GLFW_JOYSTICK_1; j <= GLFW.GLFW_JOYSTICK_LAST; j++) {
            if (!GLFW.glfwJoystickIsGamepad(j) || !GLFW.glfwGetGamepadState(j, gp)) continue;
            int[] map = {GLFW.GLFW_GAMEPAD_BUTTON_A, GLFW.GLFW_GAMEPAD_BUTTON_B, GLFW.GLFW_GAMEPAD_BUTTON_X, GLFW.GLFW_GAMEPAD_BUTTON_Y, GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER, GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER};
            int b = 0;
            for (int i = 0; i < map.length; i++) if (gp.buttons(map[i]) == GLFW.GLFW_PRESS) b |= 1 << i;
            if (gp.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER) > 0) b |= 1 << 6;
            if (gp.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) > 0) b |= 1 << 7;
            int[] rest = {GLFW.GLFW_GAMEPAD_BUTTON_BACK, GLFW.GLFW_GAMEPAD_BUTTON_START, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB, GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB};
            for (int i = 0; i < rest.length; i++) if (gp.buttons(rest[i]) == GLFW.GLFW_PRESS) b |= 1 << (8 + i);
            float lx = gp.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X), ly = gp.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y);
            if (ly < -0.5f) b |= 1 << 16; if (ly > 0.5f) b |= 1 << 17; if (lx < -0.5f) b |= 1 << 18; if (lx > 0.5f) b |= 1 << 19;
            return b;
        }
        return -2;   // (none)
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt) {
        int b = bits();
        long now = net.minecraft.Util.getMillis();
        if (b >= 0 && (b != sent || now - sentAt > 500)) {   // as it changes (and now and then, in case one was lost)
            sent = b; sentAt = now;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new NetworkMod.TvPad(tv.asLong(), seat, b));
        }
        g.fill(0, 0, width, height, 0xFF000000);
        TvClient.Scr s = TvClient.screen(tv);
        if (s != null) {   // as big as it goes, its shape kept
            float k = Math.min(width / (float) s.w, height / (float) s.h);
            int w = Math.round(s.w * k), h = Math.round(s.h * k);
            g.blit(s.rl, (width - w) / 2, (height - h) / 2, w, h, 0, 0, s.w, s.h, s.w, s.h);
        } else body(g, "Esperando la imagen del anfitrión…", width / 2 - 90, height / 2, MUTED);
        String t = "JUGADOR " + seat + (b == -2 ? " · CONECTÁ UN JOYSTICK" : "") + " · ESC: DEJAR DE JUGAR";
        g.fill(6, 6, 14 + width(t, 1f), 20, 0xC0000000);
        label(g, t, 10, 9, 1f, b == -2 ? RED : TEXT);
        super.render(g, mx, my, dt);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float dt) { }
    @Override
    public boolean isPauseScreen() { return false; }
    @Override
    public void removed() {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new NetworkMod.TvPad(tv.asLong(), seat, 0));
        NetClient.send("tvLeave", Map.of());
    }
}
