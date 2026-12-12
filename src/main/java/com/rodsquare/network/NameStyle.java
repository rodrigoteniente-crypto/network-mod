package com.rodsquare.network;

/**
 * Looks for your name over your head (0.74): they come out of capsules, as the notebook's shells and keyboards do.
 * 0 is everyone's. A colour, a gradient, something that moves, something with depth, something that answers to you
 * (your health, the radio). Each is told letter by letter: its colour, how far it is lifted, how deep it stands.
 */
final class NameStyle {
    private NameStyle() { }

    static final String[] NAMES = {"NORMAL", "ROJO", "CIAN", "DORADO", "VERDE", "ROSA", "FUEGO", "HIELO", "NEÓN", "ATARDECER",
        "ARCOÍRIS", "OLA", "PULSO", "GLITCH", "3D", "3D ORO", "NEÓN 3D", "VIDA", "RITMO", "HOLOGRÁFICO"};
    static final int[] RAR = {0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3, 3, 2, 3, 3};

    static int mix(int a, int b, float t) { return NbStyle.mix(a, b, t); }
    static int hsv(float h, float s, float v) { return 0xFF000000 | java.awt.Color.HSBtoRGB(h - (float) Math.floor(h), s, v); }

    /** Letter i of n, now: its colour. hp: the wearer's health, 0..1; beat: the radio's level near you, 0..1. */
    static int color(int s, int i, int n, long now, float hp, float beat) {
        float f = n <= 1 ? 0 : i / (float) (n - 1), t = now / 1000f;
        return switch (Math.max(0, Math.min(NAMES.length - 1, s))) {
            case 1 -> 0xFFFF1F3D; case 2 -> 0xFF00E5FF; case 3 -> 0xFFFFD23F; case 4 -> 0xFF53FC18; case 5 -> 0xFFFF6AD5;
            case 6 -> mix(0xFFFF2A00, 0xFFFFD040, f);
            case 7 -> mix(0xFF19C8FF, 0xFFFFFFFF, f);
            case 8 -> mix(0xFFFF2ED1, 0xFF19E6FF, f);
            case 9 -> mix(0xFFFF8A1E, 0xFF9A3CFF, f);
            case 10 -> hsv(f * 0.8f - t * 0.35f, 0.75f, 1f);
            case 11 -> mix(0xFF19C8FF, 0xFFFFFFFF, 0.5f + 0.5f * (float) Math.sin(t * 4 - i * 0.7));
            case 12 -> mix(0xFF6A6A66, 0xFFFFFFFF, 0.5f + 0.5f * (float) Math.sin(t * 3.2));
            case 13 -> { long h = ((now / 110) * 31 + i * 7) * 2654435761L; yield (h >>> 9) % 7 == 0 ? ((h >>> 4) % 2 == 0 ? 0xFF00F0FF : 0xFFFF2060) : 0xFFFFFFFF; }
            case 14 -> 0xFFFFFFFF;
            case 15 -> mix(0xFFFFE9A0, 0xFFFFC21E, 0.5f + 0.5f * (float) Math.sin(t * 2.5 - i * 0.6));
            case 16 -> mix(0xFFFF2ED1, 0xFF19E6FF, 0.5f + 0.5f * (float) Math.sin(t * 1.6 + i * 0.5));
            case 17 -> hp > 0.5f ? mix(0xFFFFD23F, 0xFF53FC18, (hp - 0.5f) * 2) : mix(0xFFFF1F3D, 0xFFFFD23F, hp * 2);   // VIDA: green whole, yellow hurt, red nearly gone
            case 18 -> hsv(0.95f + f * 0.25f + beat * 0.2f, 0.8f, 0.45f + 0.55f * beat);   // RITMO: lit by the radio you hear
            case 19 -> hsv(f * 0.5f + t * 0.25f + 0.1f * (float) Math.sin(t * 2 + i), 0.45f, 1f);
            default -> 0xFFFFFFFF;
        };
    }

    /** How far up (dots of the name's own size) the letter is lifted now. */
    static float lift(int s, int i, long now, float beat) {
        return switch (s) {
            case 11 -> (float) Math.sin(now / 180.0 - i * 0.8) * 1.6f;
            case 13 -> ((now / 110 * 31 + i * 13) * 2654435761L >>> 11) % 9 == 0 ? -1.5f : 0;
            case 18 -> beat * 2.2f * (float) Math.abs(Math.sin(i * 1.7 + now / 140.0));
            default -> 0;
        };
    }

    /** How many layers deep it stands (0: flat), and the colour of the ones behind. */
    static int depth(int s) { return s == 14 || s == 15 || s == 16 || s == 19 ? 3 : 0; }
    static int behind(int s, int front) { return s == 14 ? 0xFF5A5A58 : s == 15 ? 0xFF7A5200 : mix(0xFF000000, front, 0.4f); }
}
