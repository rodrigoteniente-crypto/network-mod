package com.rodsquare.network;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** The admin's edit mode for screens: you fly, [G] marks the two corners of a new screen, [H] cancels, [L] opens the list. */
final class BillEdit {
    private BillEdit() { }

    static boolean flying, ghost, checked, has, g0, h0, l0, v0;
    static char face;
    static int plane, along, row;

    static void tick(Minecraft mc) {
        if (mc.player == null) { checked = false; return; }
        boolean edit = LobbyFx.edit && mc.level != null && mc.level.dimension() == Plots.WORLD;
        if (!checked) {   // left as a ghost by an earlier session (the server forgot what you were): back to normal
            checked = true;
            if (!edit && mc.player.isSpectator() && mc.player.hasPermissions(2)) NetClient.send("adminFly", java.util.Map.of("on", 0));
        }
        if (!edit) ghost = false;
        boolean vk = edit && mc.screen == null && InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_V);
        if (vk && !v0) ghost = !ghost;
        v0 = vk;
        boolean on = edit && ghost;
        if (on != flying) { flying = on; NetClient.send("adminFly", java.util.Map.of("on", on ? 1 : 0)); }
        if (!edit) { has = false; return; }
        if (mc.screen != null) return;
        long win = mc.getWindow().getWindow();
        boolean g = InputConstants.isKeyDown(win, GLFW.GLFW_KEY_G), h = InputConstants.isKeyDown(win, GLFW.GLFW_KEY_H), l = InputConstants.isKeyDown(win, GLFW.GLFW_KEY_L);
        if (g && !g0) mark(mc);
        if (h && !h0) { has = false; say(mc, "Esquina cancelada."); }
        if (l && !l0) mc.setScreen(MenuScreen.open(MenuScreen.ADMIN));
        g0 = g; h0 = h; l0 = l;
    }

    static void say(Minecraft mc, String m) { mc.player.displayClientMessage(Component.literal(m), true); }

    static void mark(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getLookAngle();
        if (!has) {
            BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(look.scale(80)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                var dir = hit.getDirection();
                if (dir.getAxis().isVertical()) { say(mc, "Mirá una pared, no el piso ni el techo."); return; }
                var bp = hit.getBlockPos();
                face = switch (dir) { case SOUTH -> 'S'; case NORTH -> 'N'; case EAST -> 'E'; default -> 'W'; };
                boolean ns = face == 'S' || face == 'N';
                plane = ns ? bp.getZ() : bp.getX();
                along = ns ? bp.getX() : bp.getZ();
                row = bp.getY();
            } else {   // in the air: a screen that faces you, ten blocks ahead
                Vec3 pt = eye.add(look.scale(10));
                var f = mc.player.getDirection();
                face = switch (f) { case NORTH -> 'S'; case SOUTH -> 'N'; case WEST -> 'E'; default -> 'W'; };
                boolean ns = face == 'S' || face == 'N';
                plane = (int) Math.floor(ns ? pt.z : pt.x);
                along = (int) Math.floor(ns ? pt.x : pt.z);
                row = (int) Math.floor(pt.y);
            }
            has = true;
            say(mc, "Esquina 1 marcada. Mirá la opuesta y apretá G (H cancela).");
            return;
        }
        boolean ns = face == 'S' || face == 'N';
        double pv = (face == 'S' || face == 'E') ? plane + 1 : plane;
        double dl = ns ? look.z : look.x;
        if (Math.abs(dl) < 1e-4) { say(mc, "Mirá hacia el plano del cartel."); return; }
        double t = (pv - (ns ? eye.z : eye.x)) / dl;
        if (t <= 0 || t > 200) { say(mc, "Mirá hacia el plano del cartel."); return; }
        Vec3 pt = eye.add(look.scale(t));
        int a1 = (int) Math.floor(ns ? pt.x : pt.z), r1 = (int) Math.floor(pt.y);
        int x0 = Math.min(along, a1), w = Math.abs(along - a1) + 1, y0 = Math.min(row, r1), h = Math.abs(row - r1) + 1;
        if (w > 48 || h > 48) { say(mc, "Máximo 48 × 48 bloques."); return; }
        NetClient.send("adminAdd", java.util.Map.of("x0", x0, "y0", y0, "z0", plane, "w", w, "h", h, "face", String.valueOf(face)));
        has = false;
    }

    static void hud(GuiGraphics g, Minecraft mc) {
        if (!LobbyFx.edit || mc.level == null || mc.level.dimension() != Plots.WORLD || mc.screen != null) return;
        String m = "[G] " + (has ? "ESQUINA 2 · [H] CANCELAR" : "ESQUINA 1 · NUEVO CARTEL") + " · [L] LISTA · [V] FANTASMA " + (ghost ? "SÍ" : "NO");
        var c = ClientEvents.vt(m);
        int x = (g.guiWidth() - mc.font.width(c)) / 2;
        g.fill(x - 4, 6, x + mc.font.width(c) + 4, 19, 0xB0000000);
        g.drawString(mc.font, c, x, 9, 0xFFD23F, false);
    }
}
