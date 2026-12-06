package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;

/**
 * While the entry menu is up the view is not your own: it flies slowly around the city, high over the lots, looking
 * down at the centre and its towers. You yourself wait under the square, where the lift picks people up.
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

    /** A slow circle over the first blocks of lots (one turn in five minutes), always looking at the centre. */
    static void aim() {
        float t = (Util.getMillis() - since) / 1000f;
        double a = 0.72 + t * (Math.PI * 2 / 300), r = 104 + Math.sin(t * 0.05) * 8;
        double x = CityPlan.CX + 0.5 + Math.sin(a) * r, y = CityPlan.G + 74 + Math.sin(t * 0.04) * 4, z = CityPlan.CZ + 0.5 + Math.cos(a) * r;
        double dx = CityPlan.CX + 0.5 - x, dy = CityPlan.G + 24 - y, dz = CityPlan.CZ + 0.5 - z;
        cam.setPos(x, y, z);
        cam.setYRot((float) (180 - Math.toDegrees(Math.atan2(-dx, -dz))));
        cam.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }
}
