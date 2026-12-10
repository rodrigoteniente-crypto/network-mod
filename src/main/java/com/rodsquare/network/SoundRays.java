package com.rodsquare.network;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Sound by rays (your side): between a sound and your ears, how much wall there is (it comes through muffled and lower);
 * round your ears, how closed and how big the place is (the echo: more of it, and later, in a big closed room).
 */
final class SoundRays {
    private SoundRays() { }

    /** {muffle 0..1, echo 0..0.5, echo delay in ms}. */
    static float[] at(Level l, Vec3 ear, Vec3 src) {
        // the wall: the solid blocks on the straight line
        int n = 0;
        BlockPos last = null;
        double d = ear.distanceTo(src);
        Vec3 step = src.subtract(ear).scale(0.25 / Math.max(0.25, d));
        Vec3 at = ear;
        BlockPos sb = BlockPos.containing(src);
        for (int i = 0; i * 0.25 < d && i < 400; i++, at = at.add(step)) {
            BlockPos b = BlockPos.containing(at);
            if (b.equals(last) || b.equals(sb)) continue;
            last = b;
            var st = l.getBlockState(b);
            if (st.canOcclude() && !st.getCollisionShape(l, b).isEmpty()) n++;
        }
        float muffle = (float) (1 - Math.exp(-0.9 * n));
        // the room: rays out from your ears every way
        int hits = 0;
        double sum = 0;
        final int R = 18;
        for (int k = 0; k < R; k++) {
            double y = 1 - (k + 0.5) * 2 / R, r = Math.sqrt(1 - y * y), th = k * 2.399963;
            Vec3 dir = new Vec3(Math.cos(th) * r, y, Math.sin(th) * r);
            Vec3 to = ear.add(dir.scale(24));
            var h = l.clip(new ClipContext(ear, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (h.getType() == HitResult.Type.BLOCK) { hits++; sum += h.getLocation().distanceTo(ear); }
        }
        float closed = hits / (float) R, mean = hits == 0 ? 0 : (float) (sum / hits);
        float echo = 0.5f * (float) Math.pow(closed, 1.5);
        float delay = Math.max(20, Math.min(160, mean * 2 / 343f * 1000));
        return new float[]{muffle, echo, delay};
    }

    /** One listener's filters on one sound: the muffling (a low pass that closes as the wall thickens) and the room's echo. */
    static final class Fx {
        float lp, rate = 48000;
        final float[] dl = new float[48000 / 4];
        int di;
        /** Mono, in place: muffle, echo amount, echo delay (ms). */
        void run(float[] x, float muffle, float echo, float delayMs) {
            float a = 1 - 0.92f * muffle, g = 1 - 0.55f * muffle;   // (through a wall: darker and lower)
            int delay = Math.max(1, Math.min(dl.length - 1, Math.round(delayMs / 1000f * rate)));
            for (int i = 0; i < x.length; i++) {
                lp += (x[i] - lp) * a;
                float y = lp * g;
                int ri = Math.floorMod(di - delay, dl.length);
                float e = dl[ri];
                dl[di] = y + e * 0.45f;
                if (++di == dl.length) di = 0;
                x[i] = (float) Math.tanh(y + e * echo);
            }
        }
    }
}
