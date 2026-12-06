package com.rodsquare.network;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;

/**
 * While the entry menu is up the view is not your own: it glides slowly over the lots south of the centre, looking
 * down at them, at the street and at the foot of the towers. You yourself wait under the square, where the lift
 * picks people up.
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

    /** Over the first block of lots, forty blocks up, looking north and down; it drifts along the street and back. */
    static void aim() {
        float t = (Util.getMillis() - since) / 1000f;
        cam.setPos(CityPlan.CX + 28.5 + Math.sin(t * 0.045) * 34, CityPlan.G + 40 + Math.sin(t * 0.03) * 3, CityPlan.CZ + 126.5);
        cam.setYRot((float) (180 + Math.sin(t * 0.06) * 5));
        cam.setXRot(40);
    }
}
