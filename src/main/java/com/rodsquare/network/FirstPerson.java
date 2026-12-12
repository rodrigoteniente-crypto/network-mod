package com.rodsquare.network;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * First-person motion with weight: arms and weapons lag behind the look (sway), bob on an eased figure-eight when
 * walking, drop and tilt when sprinting, lift on jumps and float when falling, sink on landing with a spring,
 * lower when crouching, slide up when you switch items, and swings get a fuller arc. The camera dips on landing
 * and leans into strafes. All springs run on real time, so they feel the same at any frame rate.
 */
public final class FirstPerson {
    static long last, inspectAt = -100000;
    static float swayX, swayY, lastYaw, lastPitch, bob, bobAmp, sprint, crouch, air, landPos, landVel, roll, equip = 1;
    static boolean wasOnGround = true;
    static double lastVy;
    static int lastSlot = -1;
    static net.minecraft.world.item.ItemStack lastStack = net.minecraft.world.item.ItemStack.EMPTY;

    /** The HUD's bar, hearts and hunger hang from the same springs as the hand: they trail the look, bob with the step and dip when you land. */
    static float hudX() { return hudX(0); }
    static float hudY() { return hudY(0); }
    /** k: 0 the bar of items, 1 the hearts, 2 the hunger. Each has its own weight: they do not move as one piece. */
    static final float[] HX = {2.2f, 3.6f, 1.3f, 2.9f}, HB = {1.2f, 0.6f, 1.0f, 0.9f}, HY = {1.8f, 0.9f, 1.6f, 1.3f}, HL = {16, 26, 9, 21}, HP = {0, 1.3f, 2.6f, 0.7f};   // (0.73: 3 the experience, with a weight of its own; the hunger lighter: it hung low)
    static float hudX(int k) { return Settings.anim <= 0 ? 0 : Mth.clamp(-swayX * HX[k] + Mth.sin(bob + HP[k]) * bobAmp * HB[k], -14, 14); }
    static float hudY(int k) { return Settings.anim <= 0 ? 0 : Mth.clamp(swayY * HY[k] - landPos * HL[k] - air * (3 + 2 * k) + Math.abs(Mth.cos(bob + HP[k])) * bobAmp * HB[k], -16, 16); }

    static float approach(float cur, float target, float rate, float dt) { return cur + (target - cur) * (1 - (float) Math.exp(-rate * dt)); }

    /** Advances every spring once per frame (the hand event fires per hand; the camera event once). */
    static void update(LocalPlayer p) {
        long now = Util.getMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1000f);
        if (now == last) return;
        last = now;
        float yaw = p.getViewYRot(1), pitch = p.getViewXRot(1);
        float dYaw = Mth.wrapDegrees(yaw - lastYaw), dPitch = pitch - lastPitch;
        lastYaw = yaw; lastPitch = pitch;
        // look sway: the arm trails the camera and settles back
        swayX = approach(swayX + Mth.clamp(dYaw, -12, 12) * 0.12f, 0, 9, dt);
        swayY = approach(swayY + Mth.clamp(dPitch, -12, 12) * 0.12f, 0, 9, dt);
        double vx = p.getDeltaMovement().x, vz = p.getDeltaMovement().z, vy = p.getDeltaMovement().y;
        float speed = (float) Math.min(1, Math.sqrt(vx * vx + vz * vz) / 0.28);
        boolean ground = p.onGround();
        bobAmp = approach(bobAmp, ground ? speed : 0, 8, dt);
        bob += dt * (6.5f + 4.5f * speed) * (p.isSprinting() ? 1.25f : 1);
        sprint = approach(sprint, p.isSprinting() && speed > 0.3f ? 1 : 0, 7, dt);
        crouch = approach(crouch, p.isCrouching() ? 1 : 0, 10, dt);
        air = approach(air, ground ? 0 : (float) Mth.clamp(-vy * 2.2, -0.6, 1), 6, dt);
        if (ground && !wasOnGround && lastVy < -0.25) landVel -= (float) Math.min(1.6, -lastVy * 2.4);   // impact
        wasOnGround = ground;
        lastVy = vy;
        // landing spring: stiff, a little bounce
        landVel += (-90 * landPos - 11 * landVel) * dt;
        landPos += landVel * dt;
        float strafe = p.input == null ? 0 : -p.input.leftImpulse;
        roll = approach(roll, strafe * 1.6f, 6, dt);
        // equip: a new item rises from below
        net.minecraft.world.item.ItemStack held = p.getMainHandItem();
        if (p.getInventory().selected != lastSlot || !net.minecraft.world.item.ItemStack.isSameItem(held, lastStack)) {
            if (lastSlot != -1) equip = 0;
            lastSlot = p.getInventory().selected; lastStack = held.copy();
        }
        equip = approach(equip, 1, 7, dt);
    }

    static void hand(RenderHandEvent e) {
        Minecraft mc = Minecraft.getInstance();
        float it = (net.minecraft.Util.getMillis() - inspectAt) / 2600f;
        if (it >= 0 && it < 1 && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {   // looking it over: it comes in a little, turns to show its face, then its back, and goes back
            float in = Ui.smooth(Math.min(1, it * 5)) * Ui.smooth(Math.min(1, (1 - it) * 5));
            float turn = (float) Math.sin(Math.min(1, Math.max(0, (it - 0.15f) / 0.7f)) * Math.PI * 2);   // one way, then the other
            PoseStack ip = e.getPoseStack();
            boolean right = mc.options.mainHand().get() == net.minecraft.world.entity.HumanoidArm.RIGHT;
            float px = right ? 0.56f : -0.56f, py = -0.52f, pz = -0.72f;   // where the game holds it: it turns there, not round your eyes
            ip.translate(px, py, pz);
            ip.translate((right ? -0.14f : 0.14f) * in, 0.10f * in, 0.08f * in);
            ip.mulPose(Axis.YP.rotationDegrees((right ? -1 : 1) * (25 * in + 55 * turn * in)));
            ip.mulPose(Axis.ZP.rotationDegrees((right ? 1 : -1) * 12 * in));
            ip.mulPose(Axis.XP.rotationDegrees(-8 * in));
            ip.translate(-px, -py, -pz);
        }
        if (!Settings.sway || Settings.anim <= 0 || mc.player == null) return;
        update(mc.player);
        float s = Settings.anim;
        PoseStack ps = e.getPoseStack();
        boolean main = e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND;
        float side = main ? 1 : -1;
        // sway (lags behind the look)
        ps.translate(-swayX * 0.012f * s, swayY * 0.012f * s, 0);
        ps.mulPose(Axis.YP.rotationDegrees(-swayX * 0.6f * s));
        ps.mulPose(Axis.XP.rotationDegrees(-swayY * 0.5f * s));
        // eased figure-eight bob
        float bx = Mth.sin(bob) * 0.022f * bobAmp * s, by = -Math.abs(Mth.cos(bob)) * 0.03f * bobAmp * s;
        ps.translate(bx * side, by, 0);
        ps.mulPose(Axis.ZP.rotationDegrees(Mth.sin(bob) * 1.6f * bobAmp * s * side));
        // sprint: lower, pull in and tilt the weapon
        ps.translate(0.04f * sprint * s * side, -0.07f * sprint * s, 0.03f * sprint * s);
        ps.mulPose(Axis.XP.rotationDegrees(9 * sprint * s));
        ps.mulPose(Axis.YP.rotationDegrees(-14 * sprint * s * side));
        // airborne: rises on the jump, floats up when falling
        ps.translate(0, air * 0.05f * s, 0);
        ps.mulPose(Axis.XP.rotationDegrees(-air * 5 * s));
        // landing and crouch
        ps.translate(0, landPos * 0.09f * s - 0.05f * crouch * s, 0.04f * crouch * s);
        // equip slide
        float eq = Ui.easeOut(equip);
        ps.translate(0, -(1 - eq) * 0.5f, 0);
        ps.mulPose(Axis.XP.rotationDegrees(-(1 - eq) * 35));
        // fuller swing arc for weapons and tools
        float sw = e.getSwingProgress();
        if (sw > 0 && main) {
            float arc = Mth.sin(Ui.smooth(sw) * Mth.PI);
            ps.mulPose(Axis.YP.rotationDegrees(-arc * 10 * s));
            ps.mulPose(Axis.ZP.rotationDegrees(arc * 6 * s));
        }
    }

    static void camera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (Settings.anim <= 0 || mc.player == null || !mc.options.getCameraType().isFirstPerson()) return;
        update(mc.player);
        float s = Settings.anim;
        e.setPitch(e.getPitch() - landPos * 3.2f * s);
        e.setRoll(e.getRoll() + roll * s);
    }

    static void fov(ViewportEvent.ComputeFov e) {
        if (Settings.anim <= 0 || !e.usedConfiguredFov()) return;
        e.setFOV(e.getFOV() * (1 + 0.035 * Math.max(0, air) * Settings.anim));   // falling widens the view a touch
    }
}
