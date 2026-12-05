package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * VOLVER A NETWORK from a terminal: the camera turns to the screen and is pulled into it (zoom, spin), the view
 * breaks into pixels from the edges in, a white flash, and the server drops you back in the city.
 */
public final class Suck {
    static final long DUR = 1700;
    static double tx, ty, tz;
    static boolean sounded;

    static long t() { return Util.getMillis() - NetClient.suckAt; }
    static boolean active() { return NetClient.suckAt > 0 && t() < DUR + 600; }
    static float p() { return Math.min(1, t() / (float) DUR); }

    /** Where the terminal's screen is: from the terminal message if we had it open, else what the server said. */
    static void target(double x, double y, double z) { tx = x; ty = y; tz = z; }

    static void tick(Minecraft mc) {
        if (!active()) { sounded = false; return; }
        if (!sounded) {
            sounded = true;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BEACON_DEACTIVATE, 1.8f, 0.9f));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ELYTRA_FLYING, 2f, 0.5f));
        }
    }

    static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        float f = Ui.smooth(p() * 1.6f);
        Vec3 cam = e.getCamera().getPosition();
        double x = tx == 0 && tz == 0 ? NetClient.suckX : tx, y = ty == 0 ? NetClient.suckY : ty, z = tx == 0 && tz == 0 ? NetClient.suckZ : tz;
        double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
        float yaw = (float) (Mth.atan2(dz, dx) * 180 / Math.PI) - 90, pitch = (float) (-(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180 / Math.PI));
        e.setYaw(e.getYaw() + Mth.wrapDegrees(yaw - e.getYaw()) * f);
        e.setPitch(e.getPitch() + (pitch - e.getPitch()) * f);
        float spin = Math.max(0, p() - 0.35f) / 0.65f;
        e.setRoll(spin * spin * 220);
    }

    static void fov(ViewportEvent.ComputeFov e) {
        if (!active()) return;
        float f = Ui.easeOut(p());
        e.setFOV(e.getFOV() * (1 - 0.82 * f * f));
    }

    /** The view breaks into squares, edges first, then a white flash. */
    static void overlay(GuiGraphics g, Minecraft mc, long now) {
        if (!active()) return;
        float p = p();
        int W = g.guiWidth(), H = g.guiHeight(), cell = Math.max(6, W / 64);
        for (int sy = 0; sy < H; sy += 2) g.fill(0, sy, W, sy + 1, Ui.alpha(0xFF000000, 0.18f * p));
        for (int y = 0; y < H; y += cell) for (int x = 0; x < W; x += cell) {
            double cx = (x + cell / 2.0) / W - 0.5, cy = (y + cell / 2.0) / H - 0.5;
            double edge = Math.min(1, Math.sqrt(cx * cx + cy * cy) * 1.6);
            int h = (x * 73856093) ^ (y * 19349663);
            float thr = (float) (1 - edge) * 0.75f + (Math.floorMod(h, 100) / 100f) * 0.25f;
            if (p * 1.15f > thr + 0.05f) g.fill(x, y, x + cell, y + cell, (Math.floorMod(h, 7) == 0) ? 0xFFD8C8A8 : 0xFF070707);
        }
        if (p > 0.8f) g.fill(0, 0, W, H, Ui.alpha(0xFFF4F4F2, Math.min(1, (p - 0.8f) / 0.15f)));
        long over = t() - DUR;
        if (over > 0) g.fill(0, 0, W, H, Ui.alpha(0xFFF4F4F2, 1 - over / 600f));
    }
}
