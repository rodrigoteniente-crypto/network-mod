package com.rodsquare.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The lobby as a night city, as pure data (no Minecraft classes): the server builds it, the client reads
 * the screen list to animate the LED billboards, and tools/preview renders it offline.
 *
 * Layout: a grid of streets every 64 blocks. You come up out of a subway exit in a pedestrian plaza south
 * of the main crossing. Across the crossing: MUNDO (green, left), PARCELAS (yellow, right) and, straight up
 * the promenade, the PVP arena (red). Colored lines on the ground lead to each entrance.
 */
public final class CityPlan {
    public interface Sink { void set(int x, int y, int z, String state); }

    public static final int OZ = 6000, G = 64, CELL = 64, R = 3;   // R streets each side of the center
    public static final double SPAWN_X = 0.5, SPAWN_Z = OZ + 50.5;
    public static final String[] LINE = {"bone_block", "red_concrete", "yellow_concrete"};
    public static final int[] RGB = {0xD8C8A8, 0xFF1F3D, 0xFFD23F};   // palette: hueso WORLD, rojo PVP, obra PARCELAS
    /** Entrances in the alley (x, z, kind): 0/2 side doors (recess along x), 1 the pozo in the middle. Index = route. */
    public static final int[][] DOORS = {{0, OZ + 20, 2}, {-8, OZ + 26, 1}, {7, OZ + 26, 1}};
    /** The old landmark entrances across the avenue: kept as buildings only. */
    static final int[][] LANDMARK_DOORS = {{-20, OZ - 14}, {0, OZ - 76}, {20, OZ - 14}};
    /** Textured decals (posters, graffiti) on walls; face like screens. */
    public record Decal(float x0, float y0, float plane, float w, float h, char face, String tex, float rot, int rgb) {}
    public static final List<Decal> DECALS = new ArrayList<>();
    public static final List<int[]> MANHOLES = new ArrayList<>();
    /** Every tower box (x0, z0, x1, z1, top y), for the client's neon outlines. */
    public static final List<int[]> TOWERS = new ArrayList<>();
    /** Strings of bulbs hung across the alley: x0,y0,z0, x1,y1,z1. */
    public static final List<float[]> STRINGS = new ArrayList<>();
    /** Lit shaft windows (x, y, z, inward dx, inward dz) and alley lamp heads, for the client's glows. */
    public static final List<int[]> GLOWS = new ArrayList<>();
    public static final List<int[]> LAMPS = new ArrayList<>();

    /** An LED billboard on a facade: x0..x0+w along the face, y0..y0+h, at plane z (or x); face = direction it looks at. */
    public record Screen(int x0, int y0, int z0, int w, int h, char face, int kind, int rgb, String text) {}
    public static final int WAVE = 0, MOSAIC = 1, TEXT = 2, DEST = 3, LOGO = 4;
    /** Tower tops that blink red. */
    public static final List<int[]> BEACONS = new ArrayList<>();
    public static final List<Screen> SCREENS = new ArrayList<>();
    /** Rooftop searchlight bases. */
    public static final List<int[]> SEARCHLIGHTS = new ArrayList<>();

    final Sink s;
    final Random rnd = new Random(6000);
    CityPlan(Sink s) { this.s = s; }

    static int hw(int center) { return center == 0 ? 8 : 6; }   // half width of a street by its center offset

    /** Screens, beacons and searchlights are computed without building, so the client knows them too. */
    static void layout() {
        new CityPlan((x, y, z, st) -> { }).build(false);
    }

    public static void build(Sink sink) { new CityPlan(sink).build(true); }

    boolean real;
    void build(boolean real) {
        this.real = real;
        if (!real) { SCREENS.clear(); BEACONS.clear(); SEARCHLIGHTS.clear(); DECALS.clear(); MANHOLES.clear(); TOWERS.clear(); STRINGS.clear(); GLOWS.clear(); LAMPS.clear(); }
        ground();
        monoliths();
        alley();
        plaza();
        lines();
        shaft();
    }

    void set(int x, int y, int z, String st) { if (real) s.set(x, y, z, st.contains(":") ? st : "minecraft:" + st); }
    void fill(int x0, int y0, int z0, int x1, int y1, int z1, String st) {
        if (!real) return;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, st);
    }
    void screen(int x0, int y0, int z0, int w, int h, char face, int kind, int rgb, String text) {
        if (!real) SCREENS.add(new Screen(x0, y0, z0, w, h, face, kind, rgb, text));
        // dark backing panel so the light reads as a screen
        if (face == 'S' || face == 'N') fill(x0, y0, z0, x0 + w - 1, y0 + h - 1, z0, "black_concrete");
        else fill(z0, y0, x0, z0, y0 + h - 1, x0 + w - 1, "black_concrete");   // for E/W: z0 is the x plane, x0 the z start
    }

    // ------------------------------------------------------------------ streets

    /** Distance across the nearest street along one axis (0 = center line) and that street's center. */
    static int[] street(int v) { int c = Math.floorDiv(v + CELL / 2, CELL) * CELL; return new int[]{Math.abs(v - c), c}; }

    /** Dark stone everywhere and a single avenue east-west (where the cars run), with sidewalks and lamps. */
    void ground() {
        int lim = R * CELL;
        for (int x = -lim; x <= lim; x++) for (int dz = -lim; dz <= lim; dz++) {
            int z = OZ + dz, a = Math.abs(dz);
            String b;
            if (a <= 8) {
                b = "gray_concrete";
                if (dz == 0 && Math.floorMod(x, 6) < 4) b = "yellow_concrete";
                else if (a == 4 && Math.floorMod(x, 8) < 3) b = "white_concrete";
            } else if (a <= 11) b = a == 9 ? "light_gray_concrete" : Math.floorMod(x, 3) == 0 ? "polished_andesite" : "smooth_stone";
            else b = Math.floorMod(x * 7 + dz * 13, 11) == 0 ? "polished_blackstone" : "blackstone";
            set(x, G, z, b);
            set(x, G - 1, z, "black_concrete");
        }
        for (int x = -lim + 6; x <= lim; x += 16) for (int side = -1; side <= 1; side += 2) {   // tall lamps both sides of the avenue
            if (Math.abs(x) < 14 && side > 0) continue;   // not in front of the alley mouth
            int z = OZ + side * 10;
            for (int y = G + 1; y <= G + 6; y++) set(x, y, z, "polished_blackstone_wall");
            set(x, G + 7, z, "sea_lantern");
            if (!real) LAMPS.add(new int[]{x, G + 7, z});
        }
    }

    // ------------------------------------------------------------------ monoliths

    /**
     * A few huge dark blocks instead of a city grid: heavy silhouettes, thin lit slits, ribs, one red line on top.
     * Two-block-thick shell so the slits never show an empty inside.
     */
    void monolith(int x0, int z0, int x1, int z1, int top, int lit) {
        if (!real) { TOWERS.add(new int[]{x0, z0, x1, z1, top}); BEACONS.add(new int[]{(x0 + x1) / 2, top + 1, (z0 + z1) / 2}); }
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1, shell2 = x == x0 + 1 || x == x1 - 1 || z == z0 + 1 || z == z1 - 1;
            if (!edgeX && !edgeZ && !shell2) { set(x, top, z, "black_concrete"); continue; }
            for (int y = G + 1; y <= top; y++) {
                String b;
                if (!edgeX && !edgeZ) b = "black_concrete";   // inner shell
                else {
                    int along = edgeZ ? x : z, fy = y - G;
                    boolean rib = Math.floorMod(along, 6) == 0 || edgeX && edgeZ;
                    boolean band = fy % 9 == 0;
                    boolean slit = !rib && !band && Math.floorMod(along, 6) == 3 && fy > 6 && y < top - 3;
                    if (y >= top - 1) b = "red_concrete";
                    else if (rib) b = "polished_blackstone";
                    else if (band) b = "deepslate_tiles";
                    else if (slit) b = hash(x, y / 3, z) % 100 < lit ? (hash(z, y, x) % 3 == 0 ? "pearlescent_froglight" : "ochre_froglight") : "black_stained_glass";
                    else b = "black_concrete";
                }
                set(x, y, z, b);
            }
        }
    }

    void monoliths() {
        // the tower you see through the bars at the end of the alley: a wall of light with the logo
        monolith(-26, OZ - 64, 26, OZ - 20, G + 150, 18);
        screen(-21, G + 16, OZ - 19, 43, 40, 'S', LOGO, 0xF4F4F2, "");
        screen(-21, G + 60, OZ - 19, 43, 12, 'S', TEXT, 0xF4F4F2, "NETWORK");
        screen(-21, G + 76, OZ - 19, 43, 8, 'S', TEXT, 0xFF1F3D, "RODSQUARE.ONLINE");
        // its two shoulders
        monolith(-86, OZ - 52, -38, OZ - 22, G + 112, 14);
        screen(-80, G + 22, OZ - 21, 36, 16, 'S', TEXT, 0xF4F4F2, "RODSQUARE.ONLINE");
        screen(-80, G + 42, OZ - 21, 36, 22, 'S', WAVE, 0xFF1F3D, "");
        monolith(38, OZ - 52, 86, OZ - 22, G + 124, 14);
        screen(45, G + 22, OZ - 21, 36, 26, 'S', MOSAIC, 0xD8C8A8, "");
        screen(45, G + 52, OZ - 21, 36, 12, 'S', TEXT, 0xFFD23F, "NETWORK");
        // a back row: very tall and thin, almost black, red lights on top
        int[][] back = {{-150, -110, 196}, {-96, -128, 176}, {-40, -150, 212}, {32, -136, 188}, {92, -118, 200}, {150, -104, 170}};
        for (int[] t : back) monolith(t[0] - 9, OZ + t[1] - 9, t[0] + 9, OZ + t[1] + 9, G + t[2] - 64, 6);
        // mass behind both alley walls and closing the south: the alley is a crack between heavy blocks
        monolith(-64, OZ + 14, -13, OZ + 70, G + 64, 10);
        monolith(13, OZ + 14, 64, OZ + 70, G + 72, 10);
        monolith(-64, OZ + 72, 64, OZ + 110, G + 56, 8);
        if (!real) {
            SEARCHLIGHTS.add(new int[]{-20, G + 151, OZ - 40}); SEARCHLIGHTS.add(new int[]{20, G + 151, OZ - 40});
            SEARCHLIGHTS.add(new int[]{-62, G + 113, OZ - 36}); SEARCHLIGHTS.add(new int[]{62, G + 125, OZ - 36});
            MANHOLES.add(new int[]{-30, OZ + 2}); MANHOLES.add(new int[]{24, OZ - 3});
        }
        set(-30, G, OZ + 2, "iron_block"); set(24, G, OZ - 3, "iron_block");
    }

    void block(int bi, int bj) {
        int cx0 = bi * CELL, cx1 = (bi + 1) * CELL, cz0 = bj * CELL, cz1 = (bj + 1) * CELL;
        int x0 = cx0 + hw(cx0) + 4, x1 = cx1 - hw(cx1) - 4, z0 = OZ + cz0 + hw(cz0) + 4, z1 = OZ + cz1 - hw(cz1) - 4;
        if (bj == -1 && bi == -1) { landmark(x0, z0, x1, z1, 0); return; }
        if (bj == -1 && bi == 0) { landmark(x0, z0, x1, z1, 2); return; }
        if (bj == -2 && (bi == -1 || bi == 0)) { if (bi == 0) arena(); return; }
        if (bj == 0 && (bi == -1 || bi == 0)) { shibuya(x0, z0, x1, z1, bi == -1); return; }
        boolean outer = Math.abs(bi + 0.5) > 2 || Math.abs(bj + 0.5) > 2;
        int n = outer ? 2 : 2;
        int wx = (x1 - x0 + 1) / n, wz = (z1 - z0 + 1) / n;
        for (int a = 0; a < n; a++) for (int c = 0; c < n; c++) {
            int fx = 12 + rnd.nextInt(Math.max(1, wx - 13)), fz = 12 + rnd.nextInt(Math.max(1, wz - 13));
            int tx = x0 + a * wx + (wx - fx) / 2, tz = z0 + c * wz + (wz - fz) / 2;
            int h = outer ? 40 + rnd.nextInt(70) : 25 + rnd.nextInt(55);
            tower(tx, tz, tx + fx - 1, tz + fz - 1, h, rnd.nextInt(3), rnd.nextInt(4) == 0);
        }
    }

    static final String[][] SKINS = {
        {"black_concrete", "black_stained_glass", "sea_lantern"},              // glass curtain with light bands
        {"light_gray_terracotta", "black_stained_glass", "ochre_froglight"},   // punched windows, warm
        {"bricks", "black_stained_glass", "ochre_froglight"},                  // brick, warm
    };

    /** A tower shell: lit window grid or glass with light bands, rooftop with AC boxes and a blinking light. */
    void tower(int x0, int z0, int x1, int z1, int h, int skin, boolean ad) {
        String[] k = SKINS[skin];
        int top = G + h;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            if (!edge) { set(x, top, z, "smooth_stone"); continue; }
            boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
            int along = (x == x0 || x == x1) ? z : x;
            for (int y = G + 1; y <= top; y++) {
                String b = k[0];
                int fy = y - G;
                if (!corner && y < top - 1 && fy > 4) {
                    if (skin == 0) b = fy % 5 == 0 || fy % 5 == 2 ? (hash(x, y, z) % 6 == 0 ? "black_concrete" : k[2]) : k[1];
                    else if (Math.floorMod(along, 3) != 0 && fy % 4 != 0) b = hash(x, y / 4, z) % 5 < 4 ? k[2] : k[1];
                }
                if (fy <= 4 && !corner) b = fy == 4 ? "black_concrete" : Math.floorMod(along, 4) == 0 ? k[0] : (hash(x, 1, z) % 2 == 0 ? "ochre_froglight" : "glass");
                set(x, y, z, b);
            }
            set(x, top + 1, z, "smooth_stone_slab");
        }
        // AC boxes and a beacon
        set(x0 + 2, top + 1, z0 + 2, "iron_block"); set(x0 + 3, top + 1, z0 + 2, "iron_block");
        int bx = (x0 + x1) / 2, bz = (z0 + z1) / 2;
        set(bx, top + 1, bz, "redstone_lamp[lit=true]");
        if (!real) {
            BEACONS.add(new int[]{bx, top + 1, bz});
            TOWERS.add(new int[]{x0, z0, x1, z1, top});
            // a lit logo sign near the top of every tower, on a random face, sprayed in a palette color
            int[] tint = {0xFF1F3D, 0xF4F4F2, 0xFFD23F, 0xD8C8A8};
            int hh = hash(x0, z0, top), col = tint[hh % 4];
            float sw = Math.min(x1 - x0, z1 - z0) * 0.8f, sh = sw * 170f / 600f, sy = top - sh - 2;
            switch (hh % 4) {
                case 0 -> DECALS.add(new Decal(x0 + (x1 - x0 + 1 - sw) / 2f, sy, z1 + 1, sw, sh, 'S', "logo", 0, col));
                case 1 -> DECALS.add(new Decal(x0 + (x1 - x0 + 1 - sw) / 2f, sy, z0, sw, sh, 'N', "logo", 0, col));
                case 2 -> DECALS.add(new Decal(z0 + (z1 - z0 + 1 - sw) / 2f, sy, x1 + 1, sw, sh, 'E', "logo", 0, col));
                default -> DECALS.add(new Decal(z0 + (z1 - z0 + 1 - sw) / 2f, sy, x0, sw, sh, 'W', "logo", 0, col));
            }
        }
        if (h > 80 && !real && hash(x0, h, z0) % 3 == 0) SEARCHLIGHTS.add(new int[]{bx, top + 2, bz});
        if (ad && h > 30) {   // a facade ad facing the nearest street
            int w = Math.min(x1 - x0 - 3, 14), hh = Math.min(10, h / 3);
            screen(x0 + 2, top - hh - 3, z1 + 1, w, hh, 'S', hash(x0, z0, h) % 2 == 0 ? MOSAIC : WAVE, hash(x1, z1, h) % 0xFFFFFF, "");
        }
    }

    static int hash(int a, int b, int c) { int h = a * 73856093 ^ b * 19349663 ^ c * 83492791; return Math.abs(h ^ (h >>> 13)); }

    /** MUNDO (0) or PARCELAS (2): a tall tower with an entrance on the crossing and a big destination screen. */
    void landmark(int x0, int z0, int x1, int z1, int route) {
        String c = LINE[route];
        int h = route == 0 ? 120 : 105;
        tower(x0, z0, x1, z1, h, 0, false);
        int dx = LANDMARK_DOORS[route][0], fz = z1;   // south facade faces the avenue
        // colored base band and entrance recess
        for (int x = x0; x <= x1; x++) set(x, G + 5, fz, c);
        for (int x = dx - 3; x <= dx + 3; x++) for (int y = G + 1; y <= G + 7; y++) for (int d = 0; d <= 4; d++) {
            boolean frame = Math.abs(x - dx) == 3 || y == G + 7;
            set(x, y, fz - d, frame ? c : d == 4 ? "sea_lantern" : "air");
        }
        for (int x = dx - 2; x <= dx + 2; x++) for (int d = 0; d <= 4; d++) set(x, G, fz - d, c);
        // destination screen over the entrance + a side screen toward the crossing
        screen(dx - 11, G + 10, fz + 1, 23, 13, 'S', DEST, RGB[route], route == 0 ? "EL POZO" : "PARCELAS");
        int sideX = route == 0 ? x1 + 1 : x0 - 1;
        screen(z0 + 4, G + 30, sideX, 28, 10, route == 0 ? 'E' : 'W', LOGO, 0xF4F4F2, "");
        screen(z0 + 4, G + 44, sideX, 28, 8, route == 0 ? 'E' : 'W', TEXT, 0xF4F4F2, route == 0 ? "RODSQUARE.ONLINE" : "NETWORK");
        if (!real) SEARCHLIGHTS.add(new int[]{(x0 + x1) / 2, G + h + 2, (z0 + z1) / 2});
    }

    /** PVP arena at the end of the promenade: wide, low, red. */
    void arena() {
        int x0 = -40, x1 = 40, z0 = OZ - 124, z1 = OZ - 75, top = G + 22;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            if (!edge) { set(x, top, z, "black_concrete"); continue; }
            for (int y = G + 1; y <= top; y++) set(x, y, z, y % 6 == 0 ? "red_concrete" : y == top ? "red_concrete" : "black_concrete");
        }
        int dx = LANDMARK_DOORS[1][0];
        for (int x = dx - 4; x <= dx + 4; x++) for (int y = G + 1; y <= G + 8; y++) for (int d = 0; d <= 4; d++) {
            boolean frame = Math.abs(x - dx) == 4 || y == G + 8;
            set(x, y, z1 - d, frame ? "red_concrete" : d == 4 ? "redstone_lamp[lit=true]" : "air");
        }
        for (int x = dx - 3; x <= dx + 3; x++) for (int d = 0; d <= 4; d++) set(x, G, z1 - d, "red_concrete");
        screen(-20, G + 10, z1 + 1, 41, 11, 'S', DEST, RGB[1], "PVP · PRÓXIMAMENTE");
        if (!real) { SEARCHLIGHTS.add(new int[]{-36, top + 1, z1 - 4}); SEARCHLIGHTS.add(new int[]{36, top + 1, z1 - 4}); }
    }

    /** The two blocks around the plaza: towers wrapped in screens, like a big crossing at night. */
    void shibuya(int x0, int z0, int x1, int z1, boolean west) {
        tower(x0, z0, x1, z1, west ? 60 : 75, 0, false);
        int face = west ? x1 + 1 : x0 - 1;   // toward the plaza
        char f = west ? 'E' : 'W';
        screen(z0 + 2, G + 8, face, 18, 12, f, west ? LOGO : MOSAIC, 0xFF3DB0, "");
        screen(z0 + 22, G + 8, face, 14, 22, f, TEXT, 0xF4F4F2, west ? "RODSQUARE.ONLINE" : "NETWORK");
        screen(x0 + 3, G + 10, z0 - 1, x1 - x0 - 5, 16, 'N', west ? WAVE : MOSAIC, west ? 0xD8C8A8 : 0xFF1F3D, "");
        screen(x0 + 6, G + 34, z0 - 1, x1 - x0 - 11, 12, 'N', LOGO, 0xF4F4F2, "");
    }

    // ------------------------------------------------------------------ plaza, lines, lamps

    /** Pedestrian plaza: subway exit, planters with trees, benches. */
    void plaza() {
        int ez = OZ + 52;
        for (int x = -3; x <= 3; x++) for (int z = ez; z <= ez + 6; z++) {   // subway exit: glass canopy over stairs going down
            boolean wall = Math.abs(x) == 3 || z == ez + 6;
            for (int y = G + 1; y <= G + 3; y++) set(x, y, z, wall ? "glass" : "air");
            set(x, G + 4, z, Math.abs(x) == 3 || z == ez || z == ez + 6 ? "black_concrete" : "glass");
        }
        for (int x = -2; x <= 2; x++) for (int z = ez + 1; z <= ez + 5; z++) set(x, G, z, "polished_deepslate_stairs[facing=north]");
        set(-3, G + 5, ez, "sea_lantern"); set(3, G + 5, ez, "sea_lantern");
        for (int x = -2; x <= 2; x++) set(x, G + 5, ez, "yellow_concrete");

    }

    /** Colored lines from the subway exit to each entrance. */
    void lines() {
        for (int z = OZ + 49; z >= OZ + 26; z--) { set(-1, G, z, LINE[1]); set(1, G, z, LINE[2]); }
        for (int x = -5; x <= -1; x++) set(x, G, OZ + 26, LINE[1]);
        for (int x = 1; x <= 5; x++) set(x, G, OZ + 26, LINE[2]);
        for (int z = OZ + 49; z >= OZ + 24; z--) set(0, G, z, LINE[0]);
    }

    /**
     * The lobby is a dead-end alley between brick buildings: you come up from the subway, the avenue with its cars
     * is behind iron bars at the far end, and the three ways out are a door on each side and the pozo in the middle.
     */
    void alley() {
        int z0 = OZ + 12, z1 = OZ + 58, top = G + 34;   // taller, darker walls: the alley is a crack between heavy blocks
        // buildings that make the alley walls, and the closed south end
        for (int x = -11; x <= 11; x++) for (int z = z0; z <= z1 + 1; z++) {
            boolean inner = Math.abs(x) <= 5 && z < z1;
            if (inner) continue;
            for (int y = G + 1; y <= top; y++) {
                boolean face = Math.abs(x) == 6 || z == z1;
                String b = "deepslate_bricks";
                if (face) {
                    int h = hash(x, y, z) % 9;
                    b = y <= G + 5 ? (h < 2 ? "cracked_stone_bricks" : "bricks")   // warm brick at street level, dark above
                        : h == 0 ? "cracked_deepslate_bricks" : h == 1 ? "polished_blackstone_bricks" : "deepslate_bricks";
                    if ((y - G) % 9 == 0) b = "deepslate_tiles";   // heavy floor bands
                    int along = Math.abs(x) == 6 ? z : x;
                }
                if (y == top) b = "polished_blackstone_slab";
                if (y == top - 1 && face) b = "red_concrete";   // one red line along the top edge
                set(x, y, z, b);
            }
        }
        // facades: windows two columns wide on every floor, each with a room behind (lamp, shelves, curtain or dark)
        String[] rooms = {"black_concrete", "bookshelf", "red_wool", "pearlescent_froglight", "ochre_froglight", "ochre_froglight", "verdant_froglight"};
        for (int side = -1; side <= 1; side += 2) for (int z = z0; z < z1; z++) for (int y = G + 6; y < top - 1; y++) {
            int fy = y - G, col = Math.floorMod(z, 4);
            if (fy % 4 == 0 || col == 0 || col == 3) continue;
            int room = hash(side, y / 4, z / 4) % rooms.length;
            set(side * 6, y, z, room == 0 ? "black_stained_glass" : "glass");
            set(side * 7, y, z, rooms[room]);
            if (fy % 4 == 1 && col == 1 && fy >= 9 && hash(side, y, z) % 4 == 0) set(side * 5, y - 1, z, "smooth_stone");   // AC unit under the window
            if (fy % 4 == 1 && col == 1 && fy >= 9 && hash(z, y, side) % 6 == 1) {   // a tiny balcony with plants
                for (int dz = 0; dz <= 1; dz++) { set(side * 5, y - 1, z + dz, "dark_oak_slab[type=top]"); set(side * 4, y, z + dz, "dark_oak_fence"); }
                set(side * 5, y, z, "potted_fern");
            }
        }
        for (int x = -5; x <= 5; x++) for (int y = G + 6; y < top - 1; y++) {   // the closed south end too
            int fy = y - G, col = Math.floorMod(x, 4);
            if (fy % 4 == 0 || col == 0 || col == 3) continue;
            int room = hash(x, y / 4, z1) % rooms.length;
            set(x, y, z1, room == 0 ? "black_stained_glass" : "glass");
            set(x, y, z1 + 1, rooms[room]);
        }
        // ground floor: two little shops with lit display windows and striped awnings
        int[][] shops = {{-1, OZ + 14, OZ + 20}, {1, OZ + 31, OZ + 39}};
        String[] goods = {"ochre_froglight", "barrel[facing=east]", "shroomlight", "bookshelf", "pearlescent_froglight", "melon"};
        for (int[] sh : shops) for (int z = sh[1]; z <= sh[2]; z++) {
            int side = sh[0];
            boolean pillar = z == sh[1] || z == sh[2] || z == (sh[1] + sh[2]) / 2;
            for (int y = G + 1; y <= G + 3; y++) {
                set(side * 6, y, z, pillar ? "polished_blackstone" : y == G + 1 ? "dark_oak_planks" : "glass");
                if (!pillar) set(side * 7, y, z, goods[hash(z, y, side) % goods.length]);
            }
            set(side * 5, G + 4, z, Math.floorMod(z, 2) == 0 ? "red_wool" : "white_wool");
            if (pillar) set(side * 5, G + 3, z, "lantern[hanging=true]");
        }
        // floor: worn asphalt with cobble patches
        for (int x = -5; x <= 5; x++) for (int z = z0; z < z1; z++) {
            int h = hash(x, G, z) % 11;
            set(x, G, z, h == 0 ? "cobblestone" : h == 1 ? "andesite" : h == 2 ? "gravel" : "gray_concrete");
            for (int y = G + 1; y < top; y++) set(x, y, z, "air");
        }
        // iron bars across the mouth: you see the avenue and its cars but don't cross
        for (int x = -5; x <= 5; x++) {
            set(x, G + 1, z0, "polished_andesite");
            for (int y = G + 2; y <= G + 4; y++) set(x, y, z0, "iron_bars");
            set(x, G + 5, z0, x % 2 == 0 ? "yellow_concrete" : "black_concrete");
        }
        // side doors: a lit recess per route
        for (int r : new int[]{1, 2}) {
            int side = r == 1 ? -1 : 1, cz = DOORS[r][1];
            String c = LINE[r];
            for (int d = 6; d <= 9; d++) for (int z = cz - 2; z <= cz + 2; z++) {
                set(side * d, G, z, c);
                for (int y = G + 1; y <= G + 5; y++) set(side * d, y, z, d == 9 ? c : d == 8 && y == G + 4 ? "light" : "air");
            }
            for (int z = cz - 3; z <= cz + 3; z++) for (int y = G + 1; y <= G + 6; y++)
                if (Math.abs(z - cz) == 3 || y == G + 6) set(side * 6, y, z, c);
            screen(cz - 5, G + 8, side * 6, 11, 5, side < 0 ? 'E' : 'W', DEST, RGB[r], r == 1 ? "PVP" : "PARCELAS");
        }
        // the pozo: concentric squares in the ground (the logo's eye) with a red light deep inside
        int pz = DOORS[0][1];
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int ring = Math.max(Math.abs(dx), Math.abs(dz));
            if (ring <= 1) { for (int y = G - 5; y <= G; y++) set(dx, y, pz + dz, "air"); set(dx, G - 6, pz + dz, "redstone_lamp[lit=true]"); }
            else set(dx, G, pz + dz, ring == 3 ? "white_concrete" : "black_concrete");
        }
        for (int dx = -2; dx <= 2; dx++) for (int y = G - 5; y <= G - 1; y++) for (int dz : new int[]{-2, 2}) { set(dx, y, pz + dz, "black_concrete"); set(dz, y, pz + dx, "black_concrete"); }
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) { set(c[0], G + 1, pz + c[1], "polished_blackstone_wall"); set(c[0], G + 2, pz + c[1], "redstone_lamp[lit=true]"); }
        // clutter that makes it lived-in
        int[][] dumpsters = {{-5, OZ + 40}, {4, OZ + 46}};
        for (int[] d : dumpsters) for (int k = 0; k < 2; k++) { set(d[0], G + 1, d[1] + k, "green_concrete"); set(d[0], G + 2, d[1] + k, "iron_trapdoor[half=bottom]"); }
        for (int[] b : new int[][]{{-5, OZ + 43}, {-4, OZ + 43}, {5, OZ + 44}, {-5, OZ + 33}}) set(b[0], G + 1, b[1], hash(b[0], 0, b[1]) % 2 == 0 ? "black_wool" : "barrel[facing=up]");
        for (int z = OZ + 16; z <= OZ + 54; z += 8) for (int side = -1; side <= 1; side += 2) {   // hanging wall lamps
            int x = side * 5, zz = z + (side > 0 ? 4 : 0);
            set(x, G + 6, zz, "chain"); set(x, G + 5, zz, "lantern[hanging=true]");
            if (!real) LAMPS.add(new int[]{x, G + 5, zz});
        }
        for (int z = z0 + 2; z < z1; z += 3) for (int x = -4; x <= 4; x += 4) { set(x, G + 4, z, "light"); set(x, G + 10, z, "light"); }
        if (!real) {   // two big NETWORK signs high on the walls instead of many small ones
            DECALS.add(new Decal(OZ + 16, G + 22, -5f, 20f, 3.8f, 'E', "logo", -2f, 0xFF1F3D));
            DECALS.add(new Decal(OZ + 30, G + 25, 6f, 20f, 3.8f, 'W', "logo", 2f, 0xD8C8A8));
            TOWERS.add(new int[]{-11, z0, -6, z1 + 1, top});
            TOWERS.add(new int[]{6, z0, 11, z1 + 1, top});
        }
        // fire escapes on the east wall
        for (int y : new int[]{G + 7, G + 11, G + 15}) for (int z = OZ + 34; z <= OZ + 40; z++) {
            set(5, y, z, "dark_oak_slab[type=top]");
            set(4, y + 1, z, "iron_bars");
        }
        for (int y = G + 1; y <= G + 15; y++) set(5, y, OZ + 41, "ladder[facing=west]");
        // pipes
        for (int y = G + 1; y <= top; y++) { set(-5, y, OZ + 15, "chain"); set(5, y, OZ + 52, "chain"); }
        // manholes that steam (smoke is drawn by the client)
        for (int[] m : new int[][]{{-2, OZ + 44}, {2, OZ + 33}, {-3, OZ + 16}}) { set(m[0], G, m[1], "iron_block"); if (!real) MANHOLES.add(m); }
        // screens on the walls, posters and graffiti
        screen(OZ + 32, G + 10, -6, 24, 8, 'E', TEXT, 0xF4F4F2, "RODSQUARE.ONLINE");
        screen(OZ + 42, G + 10, 6, 16, 9, 'W', LOGO, 0xF4F4F2, "");
        if (!real) {
            for (int i = 0; i < 4; i++) {
                DECALS.add(new Decal(OZ + 30 + i * 3.2f, G + 1.6f, -5f, 2f, 3f, 'E', "poster", (hash(i, 1, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
                DECALS.add(new Decal(OZ + 47 + i * 3.2f, G + 1.6f, 6f, 2f, 3f, 'W', "poster", (hash(i, 3, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
            }
            DECALS.add(new Decal(OZ + 44, G + 1.2f, -5f, 8f, 1.55f, 'E', "logo", -4f, 0xFF1F3D));
            DECALS.add(new Decal(OZ + 18, G + 2f, 6f, 7f, 1.35f, 'W', "logo", 3f, 0xF4F4F2));
            DECALS.add(new Decal(-4.5f, G + 2.5f, z1, 9f, 1.7f, 'N', "logo", -2f, 0xFFD23F));
            DECALS.add(new Decal(OZ + 51, G + 4.5f, -5f, 5f, 0.95f, 'E', "logo", 6f, 0xD8C8A8));
        }
    }

    /** Street lamps along every sidewalk. */
    void lamps() {
        int lim = R * CELL;
        for (int x = -lim; x <= lim; x += 12) for (int dz = -lim; dz <= lim; dz++) {
            int[] sz = street(dz);
            if (sz[0] != hw(sz[1]) + 2 || street(x)[0] <= hw(street(x)[1]) + 3) continue;
            int z = OZ + dz;
            for (int y = G + 1; y <= G + 4; y++) set(x, y, z, "polished_blackstone_wall");
            set(x, G + 5, z, "sea_lantern");
        }
    }

    /** The intro: a deep liminal shaft you fall down when you join (the "pozo" of the logo). */
    public static final int SHAFT_X = 0, SHAFT_Z = OZ + 600, SHAFT_TOP = G + 150, SHAFT_BOTTOM = G + 30;
    void shaft() {
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) for (int y = SHAFT_BOTTOM; y <= SHAFT_TOP + 12; y++) {
            int ax = Math.abs(dx), az = Math.abs(dz), x = SHAFT_X + dx, z = SHAFT_Z + dz;
            String b;
            if (ax <= 4 && az <= 4) b = y > SHAFT_TOP - 4 && y % 6 == 0 && dx == 0 && dz == 0 ? "light" : "air";
            else {
                int depth = ax <= 4 ? az - 4 : az <= 4 ? ax - 4 : 9, along = ax <= 4 ? dx : dz;
                boolean win = depth <= 3 && (Math.abs(along) == 2 || Math.abs(along) == 3) && Math.floorMod(y, 5) >= 2 && Math.floorMod(y, 5) <= 3;
                if (!win) b = "mushroom_stem";
                else if (depth == 1) b = "air";
                else if (depth == 2) b = "glass_pane";
                else {
                    b = hash(x, y, z) % 5 == 0 ? "sea_lantern" : "white_concrete";
                    if (!real && b.equals("sea_lantern") && Math.abs(along) == 2)   // one glow per window
                        GLOWS.add(new int[]{x, y, z, ax <= 4 ? 0 : -Integer.signum(dx), ax <= 4 ? -Integer.signum(dz) : 0});
                }
            }
            set(x, y, z, b);
        }
    }

    /** Dumps the plan as "x y z state" lines for the preview renderer, then the screens as "# screen" lines. */
    public static void main(String[] a) {
        StringBuilder b = new StringBuilder();
        build((x, y, z, st) -> b.append(x).append(' ').append(y).append(' ').append(z).append(' ').append(st).append('\n'));
        for (Screen sc : SCREENS) b.append("# screen ").append(sc.x0()).append(' ').append(sc.y0()).append(' ').append(sc.z0()).append(' ')
            .append(sc.w()).append(' ').append(sc.h()).append(' ').append(sc.face()).append(' ').append(sc.kind()).append(' ').append(sc.rgb()).append('\n');
        System.out.print(b);
    }
    static { layout(); }   // last, after every other static field is set
}
