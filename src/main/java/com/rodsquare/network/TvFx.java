package com.rodsquare.network;

/**
 * How a TV sounds, put on before it is sent (so all who hear it hear it so): a small speaker in a room — the lows pushed
 * up (GRAVES), the very top a little dull, and the room answering back (ECO: a short reverb and one slap off the wall).
 * Mono, 48 kHz, one sample at a time.
 */
final class TvFx {
    static volatile boolean echo = true, bass = true;
    /** VOLUMEN, up to 200%: louder in the game than on the PC (the peaks are rounded, not clipped). */
    static volatile float gain = 1f;

    // GRAVES: a low shelf (RBJ's cookbook), +8 dB under ~140 Hz
    double b0, b1, b2, a1, a2, x1, x2, y1, y2;
    // the speaker: one pole, the top rolled off
    float lp;
    // ECO: Freeverb's four combs and two all-passes (its lengths, for 48 kHz), and a slap 220 ms later
    final float[][] comb = {new float[1214], new float[1293], new float[1390], new float[1476]};
    final int[] ci = new int[4];
    final float[] cs = new float[4];
    final float[][] ap = {new float[605], new float[480]};
    final int[] ai = new int[2];
    final float[] slap = new float[10560];
    int si;

    TvFx() {
        double fs = 48000, f0 = 140, db = 8, A = Math.pow(10, db / 40), w0 = 2 * Math.PI * f0 / fs, cos = Math.cos(w0), sin = Math.sin(w0);
        double alpha = sin / 2 * Math.sqrt(2), sq = 2 * Math.sqrt(A) * alpha;
        double B0 = A * ((A + 1) - (A - 1) * cos + sq), B1 = 2 * A * ((A - 1) - (A + 1) * cos), B2 = A * ((A + 1) - (A - 1) * cos - sq);
        double A0 = (A + 1) + (A - 1) * cos + sq, A1 = -2 * ((A - 1) + (A + 1) * cos), A2 = (A + 1) + (A - 1) * cos - sq;
        b0 = B0 / A0; b1 = B1 / A0; b2 = B2 / A0; a1 = A1 / A0; a2 = A2 / A0;
    }

    float run(float x) {
        if (bass) { double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; x = (float) y * 0.8f; }
        lp += (x - lp) * 0.55f;
        x = lp;
        if (echo) {
            float in = x * 0.1f, out = 0;
            for (int k = 0; k < 4; k++) {
                float[] b = comb[k];
                float y = b[ci[k]];
                cs[k] = y * 0.7f + cs[k] * 0.3f;   // (the walls swallow the highs first)
                b[ci[k]] = in + cs[k] * 0.76f;
                if (++ci[k] == b.length) ci[k] = 0;
                out += y;
            }
            for (int k = 0; k < 2; k++) {
                float[] b = ap[k];
                float bo = b[ai[k]], o = -out + bo;
                b[ai[k]] = out + bo * 0.5f;
                if (++ai[k] == b.length) ai[k] = 0;
                out = o;
            }
            float d = slap[si];
            slap[si] = x + d * 0.3f;
            if (++si == slap.length) si = 0;
            x = x * 0.85f + out * 0.5f + d * 0.2f;
        }
        return (float) Math.tanh(x);   // (loud peaks rounded, never clipped hard)
    }
}
