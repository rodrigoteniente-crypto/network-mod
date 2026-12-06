package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;

/**
 * While the entry menu is up the view is not your own: it hangs inside the square, among the giant screens, and
 * drifts slowly from side to side. You yourself wait under the square, where the lift picks people up.
 */
final class EntryCam {
    static Entity cam;
    static long since;
    static int asked;

    static void tick(Minecraft mc) {
        boolean want = NetClient.entryOn && mc.level != null && mc.player != null && mc.level.dimension() == Plots.WORLD;
        if (!want) {
            if (cam != null) { if (mc.getCameraEntity() == cam && mc.player != null) mc.setCameraEntity(mc.player); cam = null; }
            if (NetClient.entryOn && (mc.level == null || mc.player == null)) NetClient.entryOn = false;   // left the server on the menu
            return;
        }
        if (cam == null || cam.level() != mc.level) {
            cam = new Marker(EntityType.MARKER, mc.level);
            since = Util.getMillis();
            aim();
        }
        cam.xo = cam.getX(); cam.yo = cam.getY(); cam.zo = cam.getZ(); cam.yRotO = cam.getYRot(); cam.xRotO = cam.getXRot();
        aim();
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        if (mc.screen == null && asked++ % 30 == 0) NetClient.send("roomPc", null);   // something closed the menu: it comes back
        if (mc.screen != null) asked = 0;
    }

    /** In front of the south screen, high, looking across the square at the north one and down at the lift. */
    static void aim() {
        float t = (Util.getMillis() - since) / 1000f;
        double x = CityPlan.CX + 0.5 + Math.sin(t * 0.09) * 13, y = CityPlan.G + 41 + Math.sin(t * 0.06) * 2.5, z = CityPlan.CZ + 21.5;
        double dx = CityPlan.CX + 0.5 - x, dy = CityPlan.G + 21 - y, dz = CityPlan.CZ - 22 - z;
        cam.setPos(x, y, z);
        cam.setYRot((float) (180 - Math.toDegrees(Math.atan2(-dx, -dz))));
        cam.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }
}
