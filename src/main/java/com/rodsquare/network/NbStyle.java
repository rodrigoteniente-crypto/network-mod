package com.rodsquare.network;

/** Notebook shells and keyboards that come out of capsules: their names, rarities and looks. Shell 0 and keyboard 0 are everyone's. */
final class NbStyle {
    static final String[] SHELL = {"NEGRA", "GRAFITO", "BLANCA", "ARENA", "ROJA MATE", "AZUL METAL", "VERDE MILITAR", "CROMO", "DORADA", "CARBONO", "HOLOGRÁFICA"};
    static final int[] SHELL_RGB = {0x1C1C1C, 0x3A3D42, 0xE4E4DE, 0xC8B48A, 0x8E1B22, 0x1F4E8C, 0x4B5A2E, 0xB8BEC6, 0xD4A63A, 0x262626, 0xFFFFFF};
    static final int[] SHELL_RAR = {0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3};
    /** Taken out (the golden one): it no longer comes out, and one you had shows as the black one. */
    static boolean gone(int s) { return s == 8; }
    static final String[] KEYS = {"CLÁSICO", "OLA", "RESPIRACIÓN", "LLUVIA", "FUEGO", "ESTRELLAS", "ARCOÍRIS", "ESPECTRO",
        // 0.73: twenty more
        "SERPIENTE", "DIAGONAL", "PULSO", "TORMENTA", "MATRIX", "SIRENA", "ATARDECER", "HIELO", "LAVA", "RADAR", "TABLERO", "LATIDO",
        "AURORA", "NEÓN", "ESCÁNER", "CONFETI", "ESPIRAL", "GLITCH", "ORO", "GALAXIA"};
    static final int[] KEYS_RAR = {0, 0, 0, 1, 1, 1, 2, 3,
        0, 0, 0, 1, 1, 1, 1, 1, 2, 1, 0, 0,
        2, 2, 1, 1, 2, 2, 3, 3};
    /** The shop's backpacks (1..5) as prizes: by their price, 20 / 40 / 40 / 60 / 60. */
    static final int[] BAG_RAR = {0, 1, 1, 2, 2};

    /** What a capsule can hold: groups of things, never single ones. */
    static final String[] GROUPS = {"STICKERS", "PARCHES", "COLGANTES", "CARCASAS", "TECLADOS", "MOCHILAS", "CABEZA", "TORSO", "PIERNAS", "PIES", "NOMBRES"};
    static final String[] FONTS = {"VT323", "MONO", "MINECRAFT"};

    static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t), g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t), bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** A shell's colour now, at x (0..1) across it: the holographic one runs through the colours. */
    static int shell(int s, long now, float x) {
        s = Math.max(0, Math.min(SHELL.length - 1, s));
        if (gone(s)) s = 0;
        if (s == 10) return 0xFF000000 | java.awt.Color.HSBtoRGB((now / 4000f + x * 0.6f) % 1, 0.45f, 0.95f);
        return 0xFF000000 | SHELL_RGB[s];
    }
    static int dark(int c, float k) { return mix(0xFF000000, c, k); }

    /** One key's light (client only): keyboard k, row r (0 the far one) and column c of 5 × 14, your colour, the radio's beat for it. */
    static int key(int k, int r, int c, int kc, float beat, long now) {
        int off = 0xFF2A2A2A, rows = 5, cols = 14;
        return switch (Math.max(0, Math.min(KEYS.length - 1, k))) {
            case 1 -> mix(off, kc, Math.max(beat, 0.8f * (0.5f + 0.5f * (float) Math.sin(now / 300.0 - c * 0.6))));   // OLA
            case 2 -> mix(off, kc, Math.max(beat, 0.5f + 0.5f * (float) Math.sin(now / 900.0)));   // RESPIRACIÓN
            case 3 -> { int drop = (int) ((now / 140 + c * 7L % 11) % (rows + 4)); yield mix(off, kc, Math.max(beat, r == drop ? 1 : r == drop - 1 ? 0.45f : r == drop - 2 ? 0.15f : 0)); }   // LLUVIA
            case 4 -> {   // FUEGO: from the row nearest you up, red to yellow, flickering
                float h = 1 + (float) ((Math.sin(now / 170.0 + c * 1.3) + Math.sin(now / 97.0 + c * 2.1) + 2) / 4 * (rows - 1)) + beat * 2;
                int up = rows - 1 - r;
                yield up < h ? mix(0xFFFF2A00, 0xFFFFD040, up / Math.max(1f, h)) : off;
            }
            case 5 -> { long hsh = (r * 31L + c * 17L + now / 220) * 2654435761L; yield (hsh >>> 7) % 13 == 0 ? 0xFFFFFFFF : mix(off, kc, beat); }   // ESTRELLAS
            case 6 -> 0xFF000000 | java.awt.Color.HSBtoRGB((c / (float) cols + now / 3000f) % 1, 0.8f, 0.5f + 0.5f * beat);   // ARCOÍRIS
            case 7 -> {   // ESPECTRO: the colours by column, the radio's bars; without the radio, a wave
                float lvl = RadioClient.on ? beat : 0.5f + 0.5f * (float) Math.sin(now / 260.0 - c * 0.5 + r);
                yield 0xFF000000 | java.awt.Color.HSBtoRGB((c / (float) cols + now / 5000f) % 1, 0.9f, 0.18f + 0.82f * lvl);
            }
            case 8 -> {   // SERPIENTE: a line of light going along the rows, turning at each end
                int len = rows * cols, at = (int) (now / 60 % len), me = r * cols + (r % 2 == 0 ? c : cols - 1 - c), d = Math.floorMod(at - me, len);
                yield mix(off, kc, Math.max(beat * 0.5f, d < 9 ? 1 - d / 9f : 0));
            }
            case 9 -> mix(off, kc, Math.max(beat, 0.5f + 0.5f * (float) Math.sin(now / 260.0 - (c + r * 2) * 0.5)));   // DIAGONAL
            case 10 -> { double d = Math.hypot(c - 6.5, (r - 2) * 2.2); yield mix(off, kc, Math.max(beat, (float) Math.max(0, Math.sin(d * 0.9 - now / 220.0)))); }   // PULSO: rings out from the middle
            case 11 -> {   // TORMENTA: dark blue, and a flash now and then down one column and its neighbours
                long slot = now / 900; int col = (int) Math.floorMod(slot * 2654435761L >>> 5, cols); float age = (now % 900) / 900f;
                float fl = slot % 3 != 0 && Math.abs(c - col) <= 1 && age < 0.25f ? 1 - age * 4 : 0;
                yield mix(mix(off, 0xFF14285A, 0.6f + 0.4f * beat), 0xFFFFFFFF, fl);
            }
            case 12 -> { int drop = (int) ((now / 110 + c * 5L % 13) % (rows + 5)); yield r == drop ? 0xFFD8FFD8 : mix(0xFF001A06, 0xFF20E040, r < drop && drop - r < 4 ? 1 - (drop - r) / 4f : beat * 0.3f); }   // MATRIX
            case 13 -> { boolean left = c < cols / 2, onL = now / 350 % 2 == 0; yield left == onL ? (left ? 0xFFFF1A1A : 0xFF1A4DFF) : mix(off, left ? 0xFFFF1A1A : 0xFF1A4DFF, 0.12f + beat * 0.3f); }   // SIRENA
            case 14 -> mix(mix(0xFFFF5A1E, 0xFF7A1E8C, (r + (float) Math.sin(now / 1500.0 + c * 0.3)) / rows), 0xFFFFD27A, beat * 0.5f);   // ATARDECER
            case 15 -> mix(0xFF0E3A5A, 0xFFE8FBFF, Math.max(beat * 0.6f, (float) Math.pow(0.5 + 0.5 * Math.sin(now / 400.0 + c * 1.7 + r * 2.9), 4)));   // HIELO
            case 16 -> mix(0xFF4A0600, 0xFFFF9A1E, Math.max(beat * 0.5f, 0.5f + 0.25f * (float) (Math.sin(now / 700.0 + c * 0.7) + Math.sin(now / 1100.0 + r * 1.3 + c * 0.2))));   // LAVA
            case 17 -> {   // RADAR: a green arm going round from the middle, its trail fading
                double ang = Math.atan2((r - 2) * 2.4, c - 6.5), arm = (now / 500.0) % (2 * Math.PI) - Math.PI, d = (arm - ang + 4 * Math.PI) % (2 * Math.PI);
                yield mix(0xFF04180A, 0xFF40FF70, Math.max(beat * 0.3f, (float) Math.max(0, 1 - d / 2.2)));
            }
            case 18 -> mix(off, kc, (r + c + now / 500) % 2 == 0 ? 1 : 0.1f + beat * 0.4f);   // TABLERO
            case 19 -> { float ph = (now % 1100) / 1100f, k1 = ph < 0.12f ? 1 - ph / 0.12f : ph > 0.22f && ph < 0.36f ? 1 - (ph - 0.22f) / 0.14f : 0; yield mix(off, kc, Math.max(beat, k1)); }   // LATIDO: two beats and a rest
            case 20 -> mix(0xFF18E08A, 0xFF8A3CFF, 0.5f + 0.5f * (float) Math.sin(now / 1300.0 + c * 0.45 + Math.sin(now / 900.0 + r)));   // AURORA
            case 21 -> (c + r + now / 300) % 4 < 2 ? mix(0xFFFF2ED1, 0xFFFFFFFF, beat * 0.4f) : mix(0xFF19E6FF, 0xFFFFFFFF, beat * 0.4f);   // NEÓN
            case 22 -> { float at = (float) (6.5 + 6.5 * Math.sin(now / 380.0)); yield mix(off, 0xFFFF1A1A, Math.max(beat * 0.4f, Math.max(0, 1 - Math.abs(c - at) / 3f))); }   // ESCÁNER
            case 23 -> { long hsh = (r * 31L + c * 17L + now / 400 * 7) * 2654435761L; yield 0xFF000000 | java.awt.Color.HSBtoRGB((hsh >>> 8 & 255) / 255f, 0.85f, 0.55f + 0.45f * beat); }   // CONFETI
            case 24 -> { double ang = Math.atan2((r - 2) * 2.4, c - 6.5), d = Math.hypot(c - 6.5, (r - 2) * 2.4); yield 0xFF000000 | java.awt.Color.HSBtoRGB((float) ((ang / (2 * Math.PI) + d * 0.08 - now / 2500.0) % 1 + 1) % 1, 0.85f, 0.6f + 0.4f * beat); }   // ESPIRAL
            case 25 -> {   // GLITCH: your colour, and now and then a row jumps to another colour for a moment
                long slot = now / 130; long hsh = (slot * 31 + r * 7) * 2654435761L;
                yield (hsh >>> 9) % 6 == 0 ? ((hsh >>> 4) % 2 == 0 ? 0xFF00F0FF : 0xFFFF2060) : (hsh >>> 13) % 17 == 0 ? 0xFFFFFFFF : mix(off, kc, 0.55f + 0.45f * beat);
            }
            case 26 -> mix(0xFF6A4A08, 0xFFFFE9A0, Math.max(beat * 0.5f, (float) Math.pow(0.5 + 0.5 * Math.sin(now / 350.0 - c * 0.8 - r * 0.6), 3)));   // ORO: a shine going over gold
            case 27 -> { long hsh = (r * 131L + c * 71L + now / 300) * 2654435761L; yield (hsh >>> 7) % 19 == 0 ? 0xFFFFFFFF : mix(0xFF160A38, 0xFF9A3CFF, 0.5f + 0.5f * (float) Math.sin(now / 1700.0 + c * 0.5 + r * 0.9) * (0.6f + 0.4f * beat)); }   // GALAXIA
            default -> mix(off, kc, beat);   // CLÁSICO: dark, filling up with the radio
        };
    }

}
