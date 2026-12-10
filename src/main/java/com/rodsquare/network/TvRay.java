package com.rodsquare.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** A TV's sound, as it reaches you through the voice chat: through the walls between you (muffled) and with your room's echo. */
final class TvRay {
    private TvRay() { }

    /** By TV: {muffle, echo, delay}, worked out on the game's thread twice a second. */
    static final Map<Long, float[]> RAYS = new java.util.concurrent.ConcurrentHashMap<>();
    static final Map<UUID, SoundRays.Fx> FX = new HashMap<>();

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.player.tickCount % 10 != 3) return;
        Vec3 ear = mc.player.getEyePosition();
        String dim = mc.level.dimension().location().toString();
        Map<Long, float[]> now = new HashMap<>();
        for (var o : TvClient.live) {
            if (!dim.equals(NetClient.s(o, "d", ""))) continue;
            for (var b : TvClient.at(o)) {
                Vec3 tv = new Vec3(b.getX() + 0.5, b.getY() + 1.2, b.getZ() + 0.5);
                if (tv.distanceTo(ear) > TvClient.cfg[1] + 8) continue;
                now.put(net.minecraft.core.BlockPos.containing(tv).asLong(), SoundRays.at(mc.level, ear, tv));
            }
        }
        RAYS.clear();
        RAYS.putAll(now);
    }

    /** The voice chat's 20 ms at a place: a TV's (one is there), through what is between. */
    static short[] sound(UUID id, double x, double y, double z, short[] pcm) {
        if (pcm == null || RAYS.isEmpty()) return pcm;
        float[] r = RAYS.get(net.minecraft.core.BlockPos.containing(x, y, z).asLong());
        if (r == null) return pcm;
        SoundRays.Fx fx;
        synchronized (FX) { fx = FX.computeIfAbsent(id, k -> new SoundRays.Fx()); }
        float[] f = new float[pcm.length];
        for (int i = 0; i < f.length; i++) f[i] = pcm[i] / 32768f;
        fx.run(f, r[0], r[1], r[2]);
        short[] out = new short[pcm.length];
        for (int i = 0; i < f.length; i++) out[i] = (short) Math.max(-32768, Math.min(32767, f[i] * 32767));
        return out;
    }
}
