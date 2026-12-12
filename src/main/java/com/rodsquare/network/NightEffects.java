package com.rodsquare.network;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;

/** Lobby sky: none. No sun, moon, stars or clouds; the background stays black so the lights do the work. */
public class NightEffects extends DimensionSpecialEffects {
    NightEffects() { super(Float.NaN, false, SkyType.NONE, false, false); }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) { return Vec3.ZERO; }
    @Override public boolean isFoggyAt(int x, int y) { return false; }

    /** The city's sky (0.72.1): the usual night with its stars, without clouds (the city's lights showed them up). */
    static class City extends DimensionSpecialEffects {
        City() { super(Float.NaN, true, SkyType.NORMAL, false, false); }
        @Override public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) { return color.multiply(brightness * 0.94 + 0.06, brightness * 0.94 + 0.06, brightness * 0.91 + 0.09); }
        @Override public boolean isFoggyAt(int x, int y) { return false; }
    }
}
