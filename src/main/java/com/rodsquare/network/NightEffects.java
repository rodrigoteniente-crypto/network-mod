package com.rodsquare.network;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;

/** Lobby sky: none. No sun, moon, stars or clouds; the background stays black so the lights do the work. */
public class NightEffects extends DimensionSpecialEffects {
    NightEffects() { super(Float.NaN, false, SkyType.NONE, false, false); }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) { return Vec3.ZERO; }
    @Override public boolean isFoggyAt(int x, int y) { return false; }
}
