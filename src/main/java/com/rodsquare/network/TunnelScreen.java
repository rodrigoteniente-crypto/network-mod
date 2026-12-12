package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.rodsquare.network.Ui.*;

/**
 * Death, then the way back. First the death cam: the view tilts and sinks, red closes in from the edges, the
 * letterbox drops and you read what you lost (everything you hadn't secured). Then a white tunnel in the shape
 * of the pozo rushes at you, faster and brighter, until it's all white and you're back in the city.
 */
public class TunnelScreen extends Screen {
    static final long DEATH = 1700, TUNNEL = 2300, WHITE = 600;
    static long start;
    final int lost = NetClient.lastLost;
    final boolean pozo = NetClient.lastPozo;
    int sounds;
    boolean sent;

    TunnelScreen() { super(Component.literal("")); start = Util.getMillis(); Loading.at = 0; }

    static long t() { return Util.getMillis() - start; }

    /** Death cam: roll and a slow look down while the death screen is up. */
    static void camera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TunnelScreen) || mc.player == null) return;
        float f = Ui.smooth(Math.min(1, t() / (float) DEATH));
        e.setRoll(e.getRoll() + f * 28);
        e.setPitch(e.getPitch() + f * 18);
    }

    static void fov(ViewportEvent.ComputeFov e) {
        if (!(Minecraft.getInstance().screen instanceof TunnelScreen)) return;
        float f = Ui.smooth(Math.min(1, t() / (float) DEATH));
        e.setFOV(e.getFOV() * (1 - 0.25 * f));
    }

    void sound(int i, net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
        if (sounds > i) return;
        sounds = i + 1;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long t = t();
        int W = width, H = height, cx = W / 2, cy = H / 2;
        if (t < DEATH) {
            sound(0, SoundEvents.WARDEN_HEARTBEAT, 0.6f, 1f);
            float f = easeOut(t / (float) DEATH);
            // red closing in from the edges
            int steps = 14;
            for (int i = 0; i < steps; i++) {
                float a = f * 0.55f * (1 - i / (float) steps);
                int inset = Math.round(i * Math.min(W, H) / 2f / steps * (1.2f - f * 0.4f));
                g.fill(0, inset, inset + 1, H - inset, alpha(0xFF5A0010, a));
                g.fill(W - inset - 1, inset, W, H - inset, alpha(0xFF5A0010, a));
                g.fill(0, 0, W, inset, alpha(0xFF5A0010, a * 0.6f));
                g.fill(0, H - inset, W, H, alpha(0xFF5A0010, a * 0.6f));
            }
            g.fill(0, 0, W, H, alpha(0xFF070707, f * 0.35f));
            int bar = Math.round(H * 0.12f * f);   // letterbox
            g.fill(0, 0, W, bar, 0xFF070707);
            g.fill(0, H - bar, W, H, 0xFF070707);
            float ta = easeOut((t - 250) / 500f);
            label(g, "CAÍSTE", cx - width("CAÍSTE", 3f) / 2, cy - 30, 3f, alpha(RED, ta));
            String line = !pozo ? "ESTABAS A SALVO: NO PERDISTE NADA" : lost > 0 ? "PERDISTE " + lost + (lost == 1 ? " OBJETO SIN GUARDAR" : " OBJETOS SIN GUARDAR") : "NO LLEVABAS NADA SIN GUARDAR";
            float la = easeOut((t - 600) / 500f);
            label(g, line, cx - width(line, 1.4f) / 2, cy + 4, 1.4f, alpha(lost > 0 && pozo ? TEXT : SOFT, la));
            if (pozo && lost > 0) body(g, "Quedó tirado donde caíste. Lo guardado vuelve con vos.", cx - font.width(ClientEvents.mono("Quedó tirado donde caíste. Lo guardado vuelve con vos.")) / 2, cy + 22, alpha(MUTED, la));
            return;
        }
        long tt = t - DEATH;
        sound(1, SoundEvents.ELYTRA_FLYING, 1.6f, 0.6f);
        if (tt > TUNNEL * 0.45f) sound(2, SoundEvents.BEACON_POWER_SELECT, 0.6f, 0.9f);
        g.fill(0, 0, W, H, 0xFF070707);
        float speed = Math.min(1, tt / (float) TUNNEL);
        // streaks radiating from the centre
        for (int i = 0; i < 48; i++) {
            double a = i * 2.39996;
            float ph = ((tt / (600f - 380 * speed)) + i * 0.137f) % 1f;
            float r0 = ph * ph * Math.max(W, H), len = 8 + 60 * speed * ph;
            int x0 = cx + (int) (Math.cos(a) * r0), y0 = cy + (int) (Math.sin(a) * r0);
            int x1 = cx + (int) (Math.cos(a) * (r0 + len)), y1 = cy + (int) (Math.sin(a) * (r0 + len));
            int n = Math.max(1, (int) len / 2);
            for (int k = 0; k <= n; k++) { int px = x0 + (x1 - x0) * k / n, py = y0 + (y1 - y0) * k / n; g.fill(px, py, px + 1, py + 1, alpha(0xFFF4F4F2, ph * (0.3f + 0.7f * speed))); }
        }
        // square rings (the pozo) flying outward, getting whiter and faster
        for (int i = 0; i < 16; i++) {
            float phase = ((tt / (900f - 560 * speed)) + i / 16f) % 1f;
            float r = (float) Math.pow(phase, 2.2) * Math.max(W, H) * 0.8f;
            int a = (int) (255 * Math.min(1, phase * 1.6f) * (0.35f + 0.65f * speed));
            int th = Math.max(1, Math.round(r / 40));
            int col = (a << 24) | (i % 5 == 0 ? 0xD8C8A8 : 0xF4F4F2);
            int ri = (int) r;
            g.fill(cx - ri, cy - ri, cx + ri, cy - ri + th, col);
            g.fill(cx - ri, cy + ri - th, cx + ri, cy + ri, col);
            g.fill(cx - ri, cy - ri, cx - ri + th, cy + ri, col);
            g.fill(cx + ri - th, cy - ri, cx + ri, cy + ri, col);
        }
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, RED);
        if (tt < 1400) {
            float a = 1 - easeOut(Math.max(0, tt - 900) / 500f);
            label(g, "VOLVIENDO A NETWORK", cx - width("VOLVIENDO A NETWORK", 2f) / 2, cy + 40, 2f, alpha(TEXT, a));
        }
        if (tt > TUNNEL - WHITE) {   // white-out
            int a = (int) Math.min(255, (tt - (TUNNEL - WHITE)) / (float) WHITE * 255);
            g.fill(0, 0, W, H, (a << 24) | 0xF4F4F2);
        }
        if (tt > TUNNEL && !sent && minecraft.player != null) {
            sent = true;
            sound(3, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.8f, 1f);
            Loading.start("REGRESANDO A NETWORK", BONE, 2400, pozo && lost > 0 ? "lo que no guardaste quedó en el exterior" : null);
            minecraft.player.respawn();
            minecraft.setScreen(null);
        }
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
}
