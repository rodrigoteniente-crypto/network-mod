package com.rodsquare.network;

/** Notebook shells and keyboards that come out of capsules: their names, rarities and looks. Shell 0 and keyboard 0 are everyone's. */
final class NbStyle {
    static final String[] SHELL = {"NEGRA", "GRAFITO", "BLANCA", "ARENA", "ROJA MATE", "AZUL METAL", "VERDE MILITAR", "CROMO", "DORADA", "CARBONO", "HOLOGRÁFICA"};
    static final int[] SHELL_RGB = {0x1C1C1C, 0x3A3D42, 0xE4E4DE, 0xC8B48A, 0x8E1B22, 0x1F4E8C, 0x4B5A2E, 0xB8BEC6, 0xD4A63A, 0x262626, 0xFFFFFF};
    static final int[] SHELL_RAR = {0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3};
    /** Taken out (the golden one): it no longer comes out, and one you had shows as the black one. */
    static boolean gone(int s) { return s == 8; }
    static final String[] KEYS = {"CLÁSICO", "OLA", "RESPIRACIÓN", "LLUVIA", "FUEGO", "ESTRELLAS", "ARCOÍRIS", "ESPECTRO"};
    static final int[] KEYS_RAR = {0, 0, 0, 1, 1, 1, 2, 3};
    /** The shop's backpacks (1..5) as prizes: by their price, 20 / 40 / 40 / 60 / 60. */
    static final int[] BAG_RAR = {0, 1, 1, 2, 2};

    /** What a capsule can hold: groups of things, never single ones. */
    static final String[] GROUPS = {"STICKERS", "PARCHES", "COLGANTES", "CARCASAS", "TECLADOS", "MOCHILAS", "CABEZA", "TORSO", "PIERNAS", "PIES"};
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
            default -> mix(off, kc, beat);   // CLÁSICO: dark, filling up with the radio
        };
    }

}
