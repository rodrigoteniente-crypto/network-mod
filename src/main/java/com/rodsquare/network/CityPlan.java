package com.rodsquare.network;

import java.util.ArrayList;
import java.util.List;

/**
 * The centre of the city, as pure data (no Minecraft classes): the server builds it, the client reads the screen
 * list to animate the billboards and light the square, and tools/preview can render it offline.
 *
 * Layout: the four city blocks around the pozo. You come up the metro stairs at the south end of a narrow alley;
 * the alley opens onto a square closed by four giant screens (one per side, over the three streets and the alley)
 * with the pozo in the middle: a black hole with red rings that drops you into EL POZO. Eight dark masses around it.
 * The PVP door is on the north side, closed.
 */
public final class CityPlan {
    public interface Sink { void set(int x, int y, int z, String state); }

    /** The city world (Plots): lot grid origin z and ground height. */
    public static final int OZ = -4000, G = 63;
    /** The pozo, centre of the four central blocks (the crossing of their inner streets). */
    public static final int CX = -4, CZ = OZ - 4;
    /** Square half size, pozo radius and depth. */
    public static final int PL = 26, POZO_R = 3, POZO_DEPTH = 90;
    /** You arrive at the bottom of the metro stairs, looking up the alley. */
    public static final double SPAWN_X = CX + 0.5, SPAWN_Y = G - 7, SPAWN_Z = CZ + 61.5;
    /** The closed PVP arena door: centre x, z of the wall it's in. */
    public static final int[] PVP = {CX - 16, CZ - 27};
    public static final int[] RGB = {0xD8C8A8, 0xFF1F3D, 0xFFD23F};   // palette: hueso POZO, rojo PVP, obra CASAS

    /** The four ways out of the square (0.69): north to the PVP, east to the market, south (the metro's alley) to the plots, west to the cinema. */
    public static final String[] WAYS = {"PVP", "MERCADO", "PARCELAS", "CINE"};
    /** The screens down the ways (and the alley's four): they show the lives going on, by turns; with none, their own animation or the admin's image. */
    public static final java.util.Set<Integer> HALL = new java.util.LinkedHashSet<>();
    /** The cinema's screen: the live the staff chose; with none, its own text or the admin's image. */
    public static int CINE_SCREEN = -1;
    /** The second PVP door, at the end of its way (the middle of its doorway, which looks west). */
    public static final int[] PVP2 = {CX + 6, CZ - 57};
    /** The counters that open the market and the city map when touched: x0, x1, y, z0, z1. */
    public static final int[] MARKET_DESK = {CX + 44, CX + 50, G + 1, CZ - 15, CZ - 15}, PLOTS_DESK = {CX + 15, CX + 17, G + 1, CZ + 48, CZ + 48};
    /** Inside the market, the plots' office and the cinema: x0, z0, x1, z1. */
    public static final int[] MARKET_BOX = {CX + 28, CZ - 24, CX + 63, CZ - 9}, PLOTS_BOX = {CX + 6, CZ + 40, CX + 20, CZ + 56}, CINE_BOX = {CX - 64, CZ + 8, CX - 29, CZ + 23};
    /** Where the cinema's sound comes from: the middle of its screen. */
    public static final int[] CINE_SOUND = {CX - 30, G + 6, CZ + 15};
    /** The square and its ways: who is in here gets the small pictures of the lives for the screens. */
    public static boolean inWays(double x, double y, double z) { return Math.abs(x - CX - 0.5) <= 70 && Math.abs(z - CZ - 0.5) <= 70 && y > G - 12 && y < G + 60; }
    public static boolean in(int[] box, double x, double y, double z) { return x >= box[0] && x < box[2] + 1 && z >= box[1] && z < box[3] + 1 && y > G - 1 && y < G + 14; }

    /** Textured decals (posters, graffiti) on walls; face like screens. */
    public record Decal(float x0, float y0, float plane, float w, float h, char face, String tex, float rot, int rgb) {}
    public static final List<Decal> DECALS = new ArrayList<>();
    public static final List<int[]> MANHOLES = new ArrayList<>();
    /** Every tower box (x0, z0, x1, z1, top y), for the client's neon outlines. */
    public static final List<int[]> TOWERS = new ArrayList<>();
    /** Strings of bulbs hung across the alley: x0,y0,z0, x1,y1,z1. */
    public static final List<float[]> STRINGS = new ArrayList<>();
    /** Lit shaft windows of the intro (x, y, z, inward dx, inward dz) and lamp heads, for the client's glows. */
    public static final List<int[]> GLOWS = new ArrayList<>();
    public static final List<int[]> LAMPS = new ArrayList<>();
    /** Heights of the red rings down the pozo. */
    public static final List<Integer> RINGS = new ArrayList<>();

    /** An LED billboard on a facade: x0..x0+w along the face, y0..y0+h, at plane z (or x); face = direction it looks at. */
    public record Screen(int x0, int y0, int z0, int w, int h, char face, int kind, int rgb, String text) {}
    public static final int WAVE = 0, MOSAIC = 1, TEXT = 2, DEST = 3, LOGO = 4;
    /** Screens that light the square: their colour is thrown onto the ground in front of them. */
    public static final int GIANT = 4;
    /** Tower tops that blink red. */
    public static final List<int[]> BEACONS = new ArrayList<>();
    public static final List<Screen> SCREENS = new ArrayList<>();
    /** Rooftop searchlight bases. */
    public static final List<int[]> SEARCHLIGHTS = new ArrayList<>();

    final Sink s;
    CityPlan(Sink s) { this.s = s; }

    /** Screens, beacons and searchlights are computed without building, so the client knows them too. */
    static void layout() { new CityPlan((x, y, z, st) -> { }).build(false); BASE = SCREENS.size(); addExtras(); }

    /** Screens the admin added by hand come after the built-in ones: "x0,y0,z0,w,h,face;..." (kept in the shared settings, so both sides know them). */
    static int BASE;
    static String EXTRAS = "";
    static void setExtras(String raw) {
        EXTRAS = raw == null ? "" : raw;
        if (SCREENS.isEmpty()) { layout(); return; }
        while (SCREENS.size() > BASE) SCREENS.remove(SCREENS.size() - 1);
        addExtras();
    }
    static void addExtras() {
        for (String e : EXTRAS.split(";")) {
            String[] v = e.split(",");
            if (v.length != 6) continue;
            try { SCREENS.add(new Screen(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]), Integer.parseInt(v[4]), v[5].charAt(0), WAVE, 0xFF1F3D, "")); } catch (RuntimeException ignored) { }
        }
    }

    public static void build(Sink sink) { new CityPlan(sink).build(true); }
    /** The intro shaft lives in the lobby dimension; built on its own. */
    public static void buildShaft(Sink sink) { CityPlan c = new CityPlan(sink); c.real = true; c.shaft(); }

    /** The intro: an endless dark field of grass (the fog hides where it ends), barely lit. In the lobby dimension. */
    public static final int FIELD_X = 0, FIELD_Z = 7600, FIELD_Y = 100;
    public static void buildField(Sink sink) {
        for (int x = -56; x <= 56; x++) for (int z = -24; z <= 124; z++) {
            sink.set(FIELD_X + x, FIELD_Y - 1, FIELD_Z + z, "minecraft:dirt");
            sink.set(FIELD_X + x, FIELD_Y, FIELD_Z + z, "minecraft:grass_block");
            int h = hash(x, 5, z);
            if (h % 5 == 0) sink.set(FIELD_X + x, FIELD_Y + 1, FIELD_Z + z, "minecraft:short_grass");
            if (Math.floorMod(x, 7) == 0 && Math.floorMod(z, 7) == 0) sink.set(FIELD_X + x, FIELD_Y + 4, FIELD_Z + z, "minecraft:light[level=6]");
        }
    }

    boolean real;
    void build(boolean real) {
        this.real = real;
        if (!real) { SCREENS.clear(); BEACONS.clear(); SEARCHLIGHTS.clear(); DECALS.clear(); MANHOLES.clear(); TOWERS.clear(); STRINGS.clear(); GLOWS.clear(); LAMPS.clear(); RINGS.clear(); NAMES.clear(); HALL.clear(); }
        ground();
        towers();
        giants();
        pozo();
        alley();
        square();
        extras();
        flat();   // after the street things, so nothing of theirs stands in the hall's door
        if (!real) shaft();   // only its glow list: the shaft itself is built in the lobby dimension
        ways();   // last: its screens come after all the ones before, so the numbers the admin's images hang on stay the same
    }

    /** Only the four ways' things (0.69), on a city that already has its centre: nothing else is touched. */
    public static void buildWays(Sink sink) { CityPlan c = new CityPlan(sink); c.real = true; c.ways(); }

    void set(int x, int y, int z, String st) { if (real) s.set(x, y, z, st.contains(":") ? st : "minecraft:" + st); }
    /** Relative to the pozo. */
    void r(int dx, int y, int dz, String st) { set(CX + dx, y, CZ + dz, st); }
    void fill(int dx0, int y0, int dz0, int dx1, int y1, int dz1, String st) {
        if (!real) return;
        for (int x = dx0; x <= dx1; x++) for (int y = y0; y <= y1; y++) for (int z = dz0; z <= dz1; z++) r(x, y, z, st);
    }
    void screen(int x0, int y0, int z0, int w, int h, char face, int kind, int rgb, String text) {
        if (!real) SCREENS.add(new Screen(x0, y0, z0, w, h, face, kind, rgb, text));
        // dark backing panel so the light reads as a screen
        if (face == 'S' || face == 'N') for (int x = x0; x < x0 + w; x++) for (int y = y0; y < y0 + h; y++) set(x, y, z0, "black_concrete");
        else for (int z = x0; z < x0 + w; z++) for (int y = y0; y < y0 + h; y++) set(z0, y, z, "black_concrete");   // for E/W: z0 is the x plane, x0 the z start
    }

    static int hash(int a, int b, int c) { int h = a * 73856093 ^ b * 19349663 ^ c * 83492791; return Math.abs(h ^ (h >>> 13)); }

    // ------------------------------------------------------------------ ground

    /** The four blocks' ground: dark tiles on the square with rings around the pozo, asphalt in the streets and the alley. */
    void ground() {
        for (int dx = -68; dx <= 67; dx++) for (int dz = -68; dz <= 67; dz++) {
            int ring = Math.max(Math.abs(dx), Math.abs(dz)), h = hash(dx, 7, dz);
            String b;
            if (ring <= PL) {   // the square
                if (ring == POZO_R + 1) b = "red_concrete";
                else if (ring <= POZO_R + 3) b = "black_concrete";
                else if ((dx == 0 || dz == 0) && ring > POZO_R + 3) b = ring % 2 == 0 ? "red_concrete" : "black_concrete";   // red lines out to the gates
                else if (ring % 6 == 0) b = "polished_deepslate";
                else b = (dx + dz) % 2 == 0 ? "polished_blackstone" : "deepslate_tiles";
            } else if (Math.abs(dx) <= 6 || Math.abs(dz) <= 6) {   // streets out of the square and the alley
                int across = Math.abs(dx) <= 6 && Math.abs(dz) > PL ? dx : dz;
                b = Math.abs(across) >= 5 ? "polished_blackstone_bricks" : across == 0 && (Math.abs(dx) + Math.abs(dz)) % 6 < 3 ? "gray_concrete" : h % 9 == 0 ? "blackstone" : "black_concrete";
            } else b = h % 11 == 0 ? "polished_blackstone" : "blackstone";
            r(dx, G, dz, b);
            r(dx, G - 1, dz, "black_concrete");
        }
    }

    // ------------------------------------------------------------------ the eight masses

    static final int[][] MASSES = {   // dx0, dz0, dx1, dz1, top above G, lit slits %
        {-66, -66, -7, -27, 118, 6}, {-66, -26, -27, -7, 64, 4},
        {6, -66, 65, -27, 136, 7}, {26, -26, 65, -7, 72, 4},
        {-66, 26, -5, 65, 100, 5}, {-66, 6, -27, 25, 58, 4},
        {4, 26, 65, 65, 108, 6}, {26, 6, 65, 25, 66, 4}};

    /**
     * A heavy dark block: two-block shell, ribs every 6, tile bands every 9, a few lit slits, a red line on top.
     * Facing the square and the alley, the ground floor is a row of dark shop windows with light behind.
     */
    void mass(int x0, int z0, int x1, int z1, int top, int lit) {
        if (!real) { TOWERS.add(new int[]{CX + x0, CZ + z0, CX + x1, CZ + z1, G + top}); BEACONS.add(new int[]{CX + (x0 + x1) / 2, G + top + 1, CZ + (z0 + z1) / 2}); }
        if (!real) return;
        r((x0 + x1) / 2, G + top + 1, (z0 + z1) / 2, "redstone_lamp");
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1, shell2 = x == x0 + 1 || x == x1 - 1 || z == z0 + 1 || z == z1 - 1;
            if (!edgeX && !edgeZ && !shell2) { r(x, G + top, z, "black_concrete"); continue; }
            boolean inner = Math.max(Math.abs(x), Math.abs(z)) <= PL + 1 || Math.abs(x) <= 6 || Math.abs(z) <= 6;   // faces the square, a street or the alley
            for (int y = G + 1; y <= G + top; y++) {
                String b;
                int fy = y - G;
                if (!edgeX && !edgeZ) b = inner && fy <= 3 && hash(x, 3, z) % 3 == 0 ? "ochre_froglight" : "black_concrete";   // inner shell: shop light behind the glass
                else {
                    int along = edgeZ ? x : z;
                    boolean rib = Math.floorMod(along, 6) == 0 || edgeX && edgeZ;
                    boolean band = fy % 9 == 0;
                    boolean slit = !rib && !band && Math.floorMod(along, 6) == 3 && fy > 6 && fy < top - 3;
                    if (fy >= top - 1) b = "red_concrete";
                    else if (inner && fy <= 3 && !(edgeX && edgeZ)) b = Math.floorMod(along, 8) == 0 ? "polished_blackstone" : "black_stained_glass";
                    else if (inner && fy == 4) b = "polished_blackstone";
                    else if (rib) b = "polished_blackstone";
                    else if (band) b = "deepslate_tiles";
                    else if (slit) b = hash(x, fy / 3, z) % 100 < lit ? (hash(z, fy, x) % 4 == 0 ? "pearlescent_froglight" : "ochre_froglight") : "black_stained_glass";
                    else b = "black_concrete";
                }
                r(x, y, z, b);
            }
        }
    }

    /** The flat at the top of the tallest tower, and the hall at its foot with the private lift: where its floor is, and the lift's pad (x, z; both floors). */
    public static final int FLAT_Y = G + 127, LIFT_X = CX + 21, LIFT_Z = CZ - 46, HALL_X = CX + 21, HALL_Z = CZ - 40;

    /**
     * The first flat: the whole top floor of the tallest tower, glass on its four sides, the city below; laid out and lit, for its
     * owner to finish. At the tower's foot, facing the square, a hall: stone and light, a desk, a red runner to the lift at the back.
     */
    void flat() {
        if (!real) return;
        int x0 = 6, z0 = -66, x1 = 65, z1 = -27, top = 136, f = FLAT_Y, y = f + 1;
        String CU = "waxed_oxidized_cut_copper", WOOD = "stripped_spruce_wood";
        // ---- the flat: light stone and wood, glass all round, a ceiling of light, a balcony with green around it
        for (int x = x0 - 2; x <= x1 + 2; x++) for (int z = z0 - 2; z <= z1 + 2; z++) {
            boolean out = x < x0 || x > x1 || z < z0 || z > z1;
            if (out) {   // the balcony: two blocks out, a rail, planters that spill over
                boolean rim = x == x0 - 2 || x == x1 + 2 || z == z0 - 2 || z == z1 + 2;
                int along = (z < z0 || z > z1) ? x : z;
                r(x, f, z, "smooth_quartz");
                if (rim) {
                    boolean planter = Math.floorMod(along, 6) < 2;
                    r(x, y, z, planter ? "azalea_leaves[persistent=true]" : "iron_bars");
                    if (planter) { r(x, f, z, "rooted_dirt"); r(x, f - 1, z, "flowering_azalea_leaves[persistent=true]"); if (Math.floorMod(along, 12) < 2) r(x, f - 2, z, "azalea_leaves[persistent=true]"); }
                }
                continue;
            }
            boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1, edge = edgeX || edgeZ, ring2 = !edge && (x == x0 + 1 || x == x1 - 1 || z == z0 + 1 || z == z1 - 1);
            if (edge) {
                int along = edgeZ ? x : z;
                boolean rib = Math.floorMod(along, 6) == 0 || edgeX && edgeZ, door = !rib && Math.floorMod(along, 12) == 3;   // a way out to the balcony every 12
                r(x, f, z, "smooth_quartz");
                for (int h = y; h <= f + 5; h++) r(x, h, z, rib ? "smooth_quartz" : door && h <= y + 1 ? "air" : "glass");
                r(x, f + 6, z, "smooth_quartz");
                continue;
            }
            boolean wood = x >= 9 && x <= 24 && z >= -42 && z <= -30 || x >= 50 && z <= -50;   // the living room and the bedroom: wood underfoot
            r(x, f, z, wood ? "spruce_planks" : Math.floorMod(x + z, 2) == 0 ? "smooth_stone" : "polished_andesite");
            for (int h = y; h <= G + top - 1; h++) r(x, h, z, h < f + 6 ? "air" : h == f + 6 ? (!ring2 && Math.floorMod(x, 3) == 1 && Math.floorMod(z, 3) == 1 ? "pearlescent_froglight" : "smooth_quartz") : "black_concrete");
        }
        // the lift's landing: the same brass frame and warm light as downstairs
        for (int x = 19; x <= 23; x++) for (int z = -48; z <= -44; z++) {
            boolean wall = x == 19 || x == 23 || z == -48 || z == -44, open = z == -44 && x >= 20 && x <= 22;
            r(x, f, z, x == 21 && z == -46 ? "sea_lantern" : "polished_blackstone");
            if (wall && !open) for (int h = 0; h < 6; h++) r(x, y + h, z, h == 5 ? "polished_deepslate" : z == -48 && x > 19 && x < 23 ? "pearlescent_froglight" : x == 19 || x == 23 ? "polished_deepslate" : "polished_blackstone");
            else if (open) r(x, y + 5, z, "polished_deepslate");
        }
        // living room, by the windows over the square
        fill(10, y, -40, 21, y, -32, "white_carpet");
        for (int x = 11; x <= 19; x++) r(x, y, -41, "quartz_stairs[facing=north]");
        for (int z = -40; z <= -37; z++) r(10, y, z, "quartz_stairs[facing=west]");
        r(10, y, -41, "quartz_block"); r(20, y, -41, WOOD); r(20, y + 1, -41, "sea_lantern");
        fill(13, y, -37, 17, y, -36, "spruce_slab[type=top]");
        // kitchen: wood below, white above
        fill(9, y, -64, 22, y, -64, WOOD);
        fill(9, y + 1, -64, 22, y + 1, -64, "smooth_quartz_slab");
        r(12, y, -64, "smoker[facing=south]"); r(13, y, -64, "blast_furnace[facing=south]"); r(16, y, -64, "cauldron"); r(19, y, -64, "barrel[facing=south]");
        fill(11, y, -60, 18, y, -59, WOOD);
        fill(11, y + 1, -60, 18, y + 1, -59, "smooth_quartz_slab");
        for (int x = 11; x <= 18; x += 2) r(x, y, -57, "spruce_stairs[facing=north]");
        // bedroom: glass walls, a wide bed, a rug
        for (int h = 0; h < 5; h++) { for (int z = -64; z <= -49; z++) if (!(z >= -57 && z <= -56 && h < 3)) r(48, y + h, z, h == 4 ? CU : "white_stained_glass"); for (int x = 48; x <= 63; x++) r(x, y + h, -49, h == 4 ? CU : "white_stained_glass"); }
        fill(52, y, -61, 60, y, -53, "white_carpet");
        for (int z = -58; z <= -56; z++) { r(59, y, z, "white_bed[facing=east,part=foot]"); r(60, y, z, "white_bed[facing=east,part=head]"); }
        fill(61, y, -59, 61, y + 2, -55, WOOD);
        r(61, y, -60, "sea_lantern"); r(61, y, -54, "sea_lantern");
        // a pool with the city behind it
        fill(47, y, -42, 61, y, -31, "smooth_quartz");
        fill(48, y, -41, 60, y, -32, "water");
        fill(47, f, -42, 61, f, -31, "sea_lantern");
        // green inside
        for (int[] g : new int[][]{{9, -30}, {22, -30}, {9, -47}, {45, -30}, {62, -47}, {30, -64}, {40, -64}, {30, -30}, {36, -30}}) { r(g[0], y, g[1], "decorated_pot"); r(g[0], y + 1, g[1], "azalea_leaves[persistent=true]"); r(g[0], y + 2, g[1], "flowering_azalea_leaves[persistent=true]"); r(g[0], y + 3, g[1], "azalea_leaves[persistent=true]"); }

        // ---- the hall, at the foot. Outside: the tower's ribs come down to the street as columns, the front is set back
        // under them (an arcade), and a planter runs along the top with green hanging over. Inside: warm, not white: a light
        // stone floor, dark walls with wooden slats and warm light between them, brass, a waterfall each side of the lift.
        int hx0 = 8, hx1 = 34, hz0 = -47, hzF = -28, hc = G + 8;
        String BR = "polished_deepslate", SLAT = "stripped_dark_oak_wood", WARM = "ochre_froglight";
        for (int x = hx0; x <= hx1 + 1; x++) for (int z = hz0 - 1; z <= hzF; z++) {
            boolean wall = x == hx1 + 1 || x == hx0 - 0 && false || z == hz0 - 1;
            if (wall) {   // dark, with a slat every 2 and warm light in the gaps
                int along = z == hz0 - 1 ? x : z;
                for (int h = G + 1; h <= hc; h++) r(x, h, z, h == hc || h == G + 1 ? "polished_blackstone" : Math.floorMod(along, 2) == 0 ? SLAT : "polished_blackstone");   // dark, with wooden slats
                continue;
            }
            boolean aisle = x >= 20 && x <= 22;
            r(x, G, z, aisle ? "polished_blackstone" : Math.floorMod(x, 4) == 0 || Math.floorMod(z, 4) == 0 ? "polished_deepslate" : "calcite");   // light stone, a dark grid, a dark way to the lift
            for (int h = G + 1; h < hc; h++) r(x, h, z, "air");
            r(x, hc, z, Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0 ? WARM : "dark_oak_planks");   // a wooden ceiling with warm light set in it
        }
        // the front: flush with the tower, its ribs and line kept; clear glass between them so the hall shows from the street; a plain doorway
        for (int x = hx0; x <= hx1; x++) {
            boolean rib = Math.floorMod(x, 6) == 0, door = x >= 20 && x <= 22, jamb = x == 19 || x == 23;
            for (int h = G + 1; h <= hc; h++) r(x, h, -27, rib || h == hc ? "polished_blackstone" : jamb ? "polished_deepslate" : door ? (h <= G + 4 ? "air" : h == G + 5 ? "polished_deepslate" : "glass") : "glass");
            if (door) for (int z = -28; z <= -27; z++) r(x, G, z, "polished_blackstone");
        }
        for (int x = 14; x <= 28; x++) for (int z = -26; z <= -21; z++) for (int h = G + 1; h <= G + 8; h++) r(x, h, z, "air");   // nothing standing in front of the door
        // inside: a desk to one side, a sofa corner to the other, a tree in the middle of each half
        fill(10, G + 1, -34, 15, G + 1, -34, SLAT);
        fill(10, G + 2, -34, 15, G + 2, -34, "smooth_quartz_slab");
        r(10, G + 2, -33, "lantern"); r(15, G + 2, -33, "lantern");
        for (int x = 26; x <= 31; x++) r(x, G + 1, -40, "dark_oak_stairs[facing=south]");
        for (int z = -39; z <= -36; z++) r(32, G + 1, z, "dark_oak_stairs[facing=west]");
        fill(27, G + 1, -37, 30, G + 1, -36, "dark_oak_slab[type=top]");
        fill(26, G, -39, 31, G, -35, "brown_wool");
        for (int[] t : new int[][]{{12, -41}, {29, -33}}) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) r(t[0] + dx, G + 1, t[1] + dz, dx == 0 && dz == 0 ? "rooted_dirt" : "polished_blackstone_slab");
            for (int h = G + 2; h <= G + 4; h++) r(t[0], h, t[1], "dark_oak_log");
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int h = G + 5; h <= G + 7; h++) if (Math.abs(dx) + Math.abs(dz) + (h - G - 6) * (h - G - 6) <= 3) r(t[0] + dx, h, t[1] + dz, hash(dx, h, dz) % 4 == 0 ? "flowering_azalea_leaves[persistent=true]" : "azalea_leaves[persistent=true]");
        }
        // the lift: a brass frame on the back wall, warm light inside; a thin waterfall each side into a lit basin
        for (int x = 18; x <= 24; x++) for (int z = -47; z <= -44; z++) {
            boolean side = x == 19 || x == 23, cab = x >= 20 && x <= 22, fall = x == 18 || x == 24;
            if (fall) {
                if (z == -47) for (int h = G + 1; h <= hc - 1; h++) r(x, h, z, h == hc - 1 ? "water" : "water[level=8]");
                if (z == -47 || z == -46) { r(x, G, z, "water"); r(x, G - 1, z, "sea_lantern"); }
                if (z == -45) r(x, G, z, "polished_blackstone_slab");
                continue;
            }
            if (side) { if (z >= -46) for (int h = G + 1; h <= G + 6; h++) r(x, h, z, BR); r(x, G, z, "polished_blackstone"); continue; }
            if (cab) {
                r(x, G, z, x == 21 && z == -46 ? "sea_lantern" : "polished_blackstone");
                for (int h = G + 1; h <= G + 5; h++) r(x, h, z, z == -47 ? "pearlescent_froglight" : "air");
                r(x, G + 6, z, BR);
            }
        }
    }

    /**
     * A flat for sale: the whole floor of a tower from fy (above G) up 8: a floor of stone and wood, a lit ceiling, the
     * floor's windows opened all round (ribs kept), and furnished: a living room, a kitchen, a dining table, a bedroom, plants.
     */
    void apartment(int x0, int z0, int x1, int z1, int fy) {
        int f = G + fy, y = f + 1, c = f + 7;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1, ring = !edge && (x == x0 + 1 || x == x1 - 1 || z == z0 + 1 || z == z1 - 1);
            int along = z == z0 || z == z1 ? x : z;
            boolean rib = Math.floorMod(along, 6) == 0 || (x == x0 || x == x1) && (z == z0 || z == z1);
            if (edge) { for (int h = y; h <= f + 6; h++) r(x, h, z, rib ? "polished_blackstone" : "glass"); continue; }
            if (ring) { r(x, f, z, "polished_blackstone"); for (int h = y; h <= f + 6; h++) r(x, h, z, "air"); r(x, c, z, "black_concrete"); continue; }
            boolean wood = (x - x0) < 18 && (z - z0) < 14 || (x1 - x) < 18 && (z - z0) < 14;
            r(x, f, z, wood ? "spruce_planks" : Math.floorMod(x + z, 2) == 0 ? "smooth_stone" : "polished_andesite");
            r(x, c, z, Math.floorMod(x - x0, 4) == 2 && Math.floorMod(z - z0, 4) == 2 ? "pearlescent_froglight" : "smooth_quartz");
        }
        int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) r(cx + dx, f, cz + dz, dx == 0 && dz == 0 ? "sea_lantern" : "red_concrete");   // where you arrive, and where you stand to go down
        // living room (near corner): an L of sofas, a low table, a rug, a screen
        int lx = x0 + 3, lz = z0 + 3;
        fill(lx + 2, y, lz + 2, lx + 11, y, lz + 9, "white_carpet");
        for (int i = 0; i < 8; i++) r(lx + 3 + i, y, lz + 10, "quartz_stairs[facing=south]");
        for (int i = 0; i < 5; i++) r(lx + 2, y, lz + 5 + i, "quartz_stairs[facing=west]");
        fill(lx + 5, y, lz + 6, lx + 8, y, lz + 7, "spruce_slab[type=top]");
        fill(lx + 4, y, lz, lx + 10, y + 3, lz, "black_concrete");
        // bedroom (far corner on the same side): a wide bed, rug, lamps, wardrobe
        int bx = x1 - 16, bz = z0 + 3;
        fill(bx + 1, y, bz + 2, bx + 12, y, bz + 10, "gray_carpet");
        for (int i = 0; i < 3; i++) { r(bx + 11, y, bz + 5 + i, "white_bed[facing=east,part=foot]"); r(bx + 12, y, bz + 5 + i, "white_bed[facing=east,part=head]"); }
        r(bx + 12, y, bz + 4, "sea_lantern"); r(bx + 12, y, bz + 8, "sea_lantern");
        fill(bx + 1, y, bz, bx + 6, y + 2, bz, "stripped_spruce_wood");
        for (int h = 0; h < 5; h++) for (int i = 0; i <= 14; i++) if (!(i >= 6 && i <= 8 && h < 3)) r(bx - 1, y + h, bz + i, "white_stained_glass");
        // kitchen (far side): a counter along the wall, an island, stools
        int kz = z1 - 3;
        fill(x0 + 4, y, kz, x0 + 20, y, kz, "stripped_spruce_wood");
        fill(x0 + 4, y + 1, kz, x0 + 20, y + 1, kz, "smooth_quartz_slab");
        r(x0 + 7, y, kz, "smoker[facing=north]"); r(x0 + 8, y, kz, "blast_furnace[facing=north]"); r(x0 + 12, y, kz, "cauldron"); r(x0 + 16, y, kz, "barrel[facing=north]");
        fill(x0 + 7, y, kz - 4, x0 + 16, y, kz - 3, "stripped_spruce_wood");
        fill(x0 + 7, y + 1, kz - 4, x0 + 16, y + 1, kz - 3, "smooth_quartz_slab");
        for (int i = 0; i < 5; i++) r(x0 + 8 + i * 2, y, kz - 6, "spruce_stairs[facing=south]");
        // dining table in the middle
        fill(cx - 4, y, cz + 3, cx + 4, y, cz + 4, "dark_oak_slab[type=top]");
        for (int i = -3; i <= 3; i += 2) { r(cx + i, y, cz + 2, "dark_oak_stairs[facing=south]"); r(cx + i, y, cz + 5, "dark_oak_stairs[facing=north]"); }
        // plants by the glass
        for (int i = x0 + 8; i < x1 - 4; i += 12) for (int z : new int[]{z0 + 2, z1 - 2}) if (z != z1 - 2 || i > x0 + 22) { r(i, y, z, "decorated_pot"); r(i, y + 1, z, "azalea_leaves[persistent=true]"); r(i, y + 2, z, "flowering_azalea_leaves[persistent=true]"); }
    }

    void towers() {
        for (int[] m : MASSES) mass(m[0], m[1], m[2], m[3], m[4], m[5]);
        if (real) for (Apartments.Apt a : Apartments.ALL) { int[] m = MASSES[Apartments.TOWER[a.tower()]]; apartment(m[0], m[1], m[2], m[3], a.y() - G); }
        if (!real) {   // searchlights on the two tallest
            SEARCHLIGHTS.add(new int[]{CX - 36, G + 119, CZ - 46}); SEARCHLIGHTS.add(new int[]{CX + 36, G + 137, CZ - 46});
            SEARCHLIGHTS.add(new int[]{CX - 36, G + 101, CZ + 46});
        }
        // bridges over the three streets and the alley mouth carry the giant screens
        fill(-6, G + 15, -28, 5, G + 46, -27, "black_concrete");
        fill(-4, G + 15, 26, 3, G + 46, 27, "black_concrete");
        fill(-28, G + 15, -6, -27, G + 46, 5, "black_concrete");
        fill(26, G + 15, -6, 27, G + 46, 5, "black_concrete");
        for (int[] u : new int[][]{{-6, -28, 5, -27}, {-4, 26, 3, 27}, {-28, -6, -27, 5}, {26, -6, 27, 5}})   // their bellies: a line of light
            for (int x = u[0]; x <= u[2]; x++) for (int z = u[1]; z <= u[3]; z++) r(x, G + 15, z, (x + z) % 3 == 0 ? "pearlescent_froglight" : "polished_blackstone");
    }

    /** The four giant screens closing the square, an LED line under each, the logo above, and logos facing the city around. */
    void giants() {
        screen(CX - 24, G + 16, CZ - 27, 48, 28, 'S', MOSAIC, 0xFF1F3D, "");
        screen(CX - 24, G + 16, CZ + 26, 48, 28, 'N', WAVE, 0xD8C8A8, "");
        screen(CZ - 24, G + 16, CX - 27, 48, 28, 'E', WAVE, 0xFF1F3D, "");
        screen(CZ - 24, G + 16, CX + 26, 48, 28, 'W', MOSAIC, 0xF4F4F2, "");
        screen(CX - 24, G + 11, CZ - 27, 48, 4, 'S', TEXT, 0xF4F4F2, "RODSQUARE.ONLINE");
        screen(CX - 24, G + 11, CZ + 26, 48, 4, 'N', TEXT, 0xFF1F3D, "NETWORK");
        screen(CZ - 24, G + 11, CX - 27, 48, 4, 'E', TEXT, 0xFFD23F, "DIAMANTES  >  TU CASA  >  MÁS GRANDE");
        screen(CZ - 24, G + 11, CX + 26, 48, 4, 'W', TEXT, 0xD8C8A8, "BAJÁ AL POZO  ·  VOLVÉ  ·  GUARDÁ");
        screen(CX - 25, G + 52, CZ - 27, 18, 6, 'S', LOGO, 0xF4F4F2, "");
        screen(CX + 7, G + 52, CZ - 27, 18, 6, 'S', LOGO, 0xF4F4F2, "");
        // to the city around: a logo high on each outer face
        screen(CX + 10, G + 96, CZ - 67, 50, 10, 'N', LOGO, 0xF4F4F2, "");
        screen(CX - 62, G + 80, CZ + 66, 50, 10, 'S', LOGO, 0xF4F4F2, "");
        screen(CZ - 60, G + 70, CX - 67, 40, 8, 'W', LOGO, 0xF4F4F2, "");
        screen(CZ + 20, G + 70, CX + 66, 40, 8, 'E', LOGO, 0xF4F4F2, "");
        screen(CX + 10, G + 82, CZ - 67, 50, 8, 'N', TEXT, 0xFF1F3D, "RODSQUARE.ONLINE");
    }

    // ------------------------------------------------------------------ the pozo

    /** A square black shaft with red rings every ten blocks and a black floor far below; on top, the lift cage. */
    void pozo() {
        int bottom = G - POZO_DEPTH;
        for (int y = bottom; y <= G; y++) {
            boolean ring = (G - y) % 10 == 5;
            if (!real && ring) RINGS.add(y);
            for (int dx = -POZO_R - 1; dx <= POZO_R + 1; dx++) for (int dz = -POZO_R - 1; dz <= POZO_R + 1; dz++) {
                boolean wall = Math.max(Math.abs(dx), Math.abs(dz)) == POZO_R + 1;
                if (y == bottom) r(dx, y, dz, "black_concrete");
                else if (wall) { if (y < G) r(dx, y, dz, ring ? "red_concrete" : "black_concrete"); }
                else r(dx, y, dz, ring && Math.abs(dx) == POZO_R && Math.abs(dz) == POZO_R ? "light[level=9]" : "air");
            }
        }
        // the lift: a grate you stand on, four posts, the gate line around it (the server opens and shuts it), its computer
        // on the north side, a roof with a red light, and a box of screens on top
        for (int dx = -POZO_R; dx <= POZO_R; dx++) for (int dz = -POZO_R; dz <= POZO_R; dz++) {
            boolean edge = Math.max(Math.abs(dx), Math.abs(dz)) == POZO_R, corner = Math.abs(dx) == POZO_R && Math.abs(dz) == POZO_R;
            r(dx, G, dz, "iron_trapdoor[half=top]");
            for (int y = G + 1; y <= G + 4; y++) r(dx, y, dz, corner ? "iron_bars" : "air");
            r(dx, G + 5, dz, edge ? "polished_blackstone" : "iron_trapdoor[half=bottom]");
            for (int y = G + 6; y <= G + 7; y++) r(dx, y, dz, edge ? "black_concrete" : "air");
        }
        r(0, G + 3, 0, "light[level=11]");
        r(0, G + 1, -POZO_R, "polished_blackstone");
        r(0, G + 2, -POZO_R, "network:computer[facing=south,lit=true]");
    }

    // ------------------------------------------------------------------ everything added after: its screens go last so the old numbers stay

    public static final java.util.Map<Integer, String> NAMES = new java.util.HashMap<>();

    /** What the admin calls screen i: its own name, or what it is. */
    public static String name(int i) {
        if (BASE > 0 && i >= BASE) return "NUEVO " + (i - BASE + 1);
        if (NAMES.containsKey(i)) return NAMES.get(i);
        if (i < GIANT) return "GIGANTE " + new String[]{"N", "S", "O", "E"}[i];
        Screen s = SCREENS.get(i);
        return switch (s.kind()) { case WAVE -> "ONDAS"; case MOSAIC -> "MOSAICO"; case TEXT -> "LED " + s.text(); case DEST -> s.text(); default -> "LOGO"; };
    }
    void named(String name, int x0, int y0, int z0, int w, int h, char face, int kind, int rgb, String text) {
        if (!real) NAMES.put(SCREENS.size(), name);
        screen(x0, y0, z0, w, h, face, kind, rgb, text);
    }

    /** A bus-stop ad panel: two posts, a 4×3 screen, a little roof over whoever looks at it. (dx, dz) is its first block. */
    void stop(String name, int dx, int dz, char face, int kind, int rgb) {
        boolean ns = face == 'S' || face == 'N';
        int fx = face == 'E' ? 1 : face == 'W' ? -1 : 0, fz = face == 'S' ? 1 : face == 'N' ? -1 : 0;
        for (int k = 0; k < 4; k++) {
            int x = ns ? dx + k : dx, z = ns ? dz : dz + k;
            r(x, G + 1, z, k == 0 || k == 3 ? "polished_blackstone_wall" : "air");
            for (int y = G + 2; y <= G + 4; y++) r(x, y, z, "black_concrete");
            for (int o = 0; o <= 2; o++) r(x + fx * o, G + 5, z + fz * o, "polished_blackstone_slab");
        }
        r((ns ? dx + 1 : dx) + fx, G + 4, (ns ? dz : dz + 1) + fz, "light[level=9]");
        if (ns) named(name, CX + dx, G + 2, CZ + dz, 4, 3, face, kind, rgb, ""); else named(name, CZ + dz, G + 2, CX + dx, 4, 3, face, kind, rgb, "");
    }

    /** A street poster: 2 wide, 3 high, on its posts, against the wall of the street. */
    void poster(String name, int dx, int dz, char face, int rgb) {
        boolean ns = face == 'S' || face == 'N';
        for (int k = 0; k < 2; k++) {
            int x = ns ? dx + k : dx, z = ns ? dz : dz + k;
            r(x, G + 1, z, "polished_blackstone_wall");
            for (int y = G + 2; y <= G + 4; y++) r(x, y, z, "black_concrete");
        }
        if (ns) named(name, CX + dx, G + 2, CZ + dz, 2, 3, face, MOSAIC, rgb, ""); else named(name, CZ + dz, G + 2, CX + dx, 2, 3, face, MOSAIC, rgb, "");
    }

    void extras() {
        // the lift's marquee: four screens on top of the cabin
        named("ASCENSOR S", CX - 3, G + 6, CZ + 3, 7, 2, 'S', TEXT, 0xFF1F3D, "EL POZO  ·  ASCENSOR");
        named("ASCENSOR N", CX - 3, G + 6, CZ - 3, 7, 2, 'N', TEXT, 0xF4F4F2, "NETWORK");
        named("ASCENSOR E", CZ - 3, G + 6, CX + 3, 7, 2, 'E', TEXT, 0xFFD23F, "BAJÁ  ·  JUNTÁ  ·  VOLVÉ");
        named("ASCENSOR O", CZ - 3, G + 6, CX - 3, 7, 2, 'W', TEXT, 0xD8C8A8, "RODSQUARE.ONLINE");
        // four stops around the pozo, each looking at it
        stop("PARADA N", 4, -14, 'S', MOSAIC, 0xFF1F3D);
        stop("PARADA S", -8, 14, 'N', MOSAIC, 0xD8C8A8);
        stop("PARADA O", -14, 4, 'E', MOSAIC, 0xFFD23F);
        stop("PARADA E", 14, -8, 'W', MOSAIC, 0xF4F4F2);
        // posters down the three streets, against their walls
        int[] rgb = {0xFF1F3D, 0xD8C8A8, 0xFFD23F, 0xF4F4F2};
        int n = 1;
        for (int k = 0; k < 3; k++) {
            poster("POSTER " + n++, -6, -34 - k * 12, 'E', rgb[k % 4]);
            poster("POSTER " + n++, 5, -40 - k * 12, 'W', rgb[(k + 1) % 4]);
            poster("POSTER " + n++, -35 - k * 12, 5, 'N', rgb[(k + 2) % 4]);
            poster("POSTER " + n++, -41 - k * 12, -6, 'S', rgb[(k + 3) % 4]);
            poster("POSTER " + n++, 33 + k * 12, 5, 'N', rgb[k % 4]);
            poster("POSTER " + n++, 39 + k * 12, -6, 'S', rgb[(k + 1) % 4]);
        }
        // the towers over the square: a tall screen on each
        named("TORRE N1", CX - 24, G + 62, CZ - 27, 16, 30, 'S', WAVE, 0xFF1F3D, "");
        named("TORRE N2", CX + 8, G + 62, CZ - 27, 16, 36, 'S', MOSAIC, 0xD8C8A8, "");
        named("TORRE S1", CX - 24, G + 48, CZ + 26, 16, 30, 'N', MOSAIC, 0xFF1F3D, "");
        named("TORRE S2", CX + 7, G + 48, CZ + 26, 16, 30, 'N', WAVE, 0xFFD23F, "");
        named("TORRE O1", CZ - 24, G + 46, CX - 27, 16, 14, 'E', MOSAIC, 0xFFD23F, "");
        named("TORRE O2", CZ + 8, G + 46, CX - 27, 16, 10, 'E', WAVE, 0xD8C8A8, "");
        named("TORRE E1", CZ - 24, G + 46, CX + 26, 16, 22, 'W', WAVE, 0xFF1F3D, "");
        named("TORRE E2", CZ + 8, G + 46, CX + 26, 16, 16, 'W', MOSAIC, 0xF4F4F2, "");
        // the square gets what the alley has: more lamps, bulbs strung from the corners to the lift, crates, posters on the walls
        for (int[] c : new int[][]{{-18, -6}, {-18, 5}, {17, -6}, {17, 5}, {-6, -18}, {5, -18}, {-6, 17}, {5, 17}}) {
            for (int y = G + 1; y <= G + 4; y++) r(c[0], y, c[1], "polished_blackstone_wall");
            r(c[0], G + 5, c[1], "sea_lantern");
            if (!real) LAMPS.add(new int[]{CX + c[0], G + 5, CZ + c[1]});
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            int x = sx < 0 ? -25 : 24, z = sz < 0 ? -25 : 24;
            r(x, G + 1, z, "barrel"); r(x, G + 2, z, "barrel"); r(x - sx, G + 1, z, "barrel"); r(x, G + 1, z - sz, "composter");
        }
        if (!real) {
            int[][] cs = {{-22, -22}, {21, -22}, {21, 21}, {-22, 21}};
            for (int k = 0; k < 4; k++) {
                int[] c = cs[k], d = cs[(k + 1) % 4];
                STRINGS.add(new float[]{CX + c[0] + 0.5f, G + 7.6f, CZ + c[1] + 0.5f, CX + Math.signum(c[0]) * 3 + 0.5f, G + 8.3f, CZ + Math.signum(c[1]) * 3 + 0.5f});
                STRINGS.add(new float[]{CX + c[0] + 0.5f, G + 7.6f, CZ + c[1] + 0.5f, CX + d[0] + 0.5f, G + 7.6f, CZ + d[1] + 0.5f});
            }
            for (int i = 0; i < 6; i++) {
                // (no posters on the north side's east half: that is the hall's glass front now)
                DECALS.add(new Decal(CX - 23 + i * 2.5f, G + 1.6f, CZ + 26f, 2f, 3f, 'N', "poster", (hash(i, 6, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
                DECALS.add(new Decal(CZ + 8 + i * 2.5f, G + 1.6f, CX - 26f, 2f, 3f, 'E', "poster", (hash(i, 7, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
                DECALS.add(new Decal(CZ - 23 + i * 2.5f, G + 1.6f, CX + 26f, 2f, 3f, 'W', "poster", (hash(i, 8, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
            }
            DECALS.add(new Decal(CX + 25, G + 11.4f, CZ - 26f, 10f, 1.95f, 'S', "logo", -2f, 0xFF1F3D));   // (over the hall's front)
            DECALS.add(new Decal(CX - 22, G + 5.4f, CZ + 26f, 10f, 1.95f, 'N', "logo", 3f, 0xD8C8A8));
            DECALS.add(new Decal(CZ + 9, G + 5.4f, CX - 26f, 10f, 1.95f, 'E', "logo", 2f, 0xFFD23F));
            DECALS.add(new Decal(CZ - 22, G + 5.4f, CX + 26f, 10f, 1.95f, 'W', "logo", -3f, 0xF4F4F2));
        }
    }

    /** What an admin put on a screen: images that take turns, an effect, the chat as one more turn, and whether it draws from the shared pool. */
    /** What a screen shows: its images (taking turns), effect, chat, shared pool; fit 0 = whole image, 1 = fills the screen
     *  (cut to it); crop: per image, which part the admin chose {centre x, centre y, zoom}, which also fills. */
    public record Spec(List<String> keys, int fx, boolean chat, boolean rand, int fit, java.util.Map<String, float[]> crop) {
        public Spec(List<String> keys, int fx, boolean chat, boolean rand) { this(keys, fx, chat, rand, 0, new java.util.HashMap<>()); }
        public Spec with(int fx, boolean chat, boolean rand) { return new Spec(keys, fx, chat, rand, fit, crop); }
        public Spec fit(int f) { return new Spec(keys, fx, chat, rand, f, crop); }
        public static Spec parse(String raw) {
            List<String> k = new ArrayList<>();
            int fx = 0, fit = 0;
            boolean chat = false, rand = false;
            java.util.Map<String, float[]> crop = new java.util.HashMap<>();
            if (raw != null) for (String part : raw.split(";")) {
                if (part.startsWith("fx=")) { try { fx = Integer.parseInt(part.substring(3)); } catch (Exception ignored) { } }
                else if (part.equals("chat=1")) chat = true;
                else if (part.equals("rand=1")) rand = true;
                else if (part.equals("fit=1")) fit = 1;
                else if (part.startsWith("c=")) { String[] v = part.substring(2).split(":"); try { if (v.length == 4) crop.put(v[0], new float[]{Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3])}); } catch (Exception ignored) { } }
                else if (!part.contains("=")) for (String key : part.split(",")) if (!key.isBlank()) k.add(key);
            }
            return new Spec(k, Math.max(0, Math.min(FX.length - 1, fx)), chat, rand, fit, crop);
        }
        public String str() {
            StringBuilder b = new StringBuilder(String.join(",", keys) + ";fx=" + fx + (chat ? ";chat=1" : "") + (rand ? ";rand=1" : "") + (fit == 1 ? ";fit=1" : ""));
            crop.forEach((key, c) -> { if (keys.contains(key)) b.append(";c=").append(key).append(':').append(c[0]).append(':').append(c[1]).append(':').append(c[2]); });
            return b.toString();
        }
        public boolean empty() { return keys.isEmpty() && !chat && !rand; }
    }
    public static final String[] FX = {"FIJO", "ZOOM", "LATIDO", "BALANCEO", "REBOTE", "GLITCH", "ESCÁNER", "COLORES", "PARPADEO", "PERSIANA", "FLOTAR", "ONDA", "GIRO", "SUBE", "BAJA"};

    // ------------------------------------------------------------------ the alley

    /**
     * The way in: you come up the metro stairs at the south end; walls of windows and fire escapes, vertical screens,
     * bulbs strung across, steam out of the manholes, and at the far end the alley opens onto the square.
     */
    void alley() {
        int z0 = 28, z1 = 65;
        // the two walls are the faces of the masses: windows two columns wide on every floor, with a room behind
        String[] rooms = {"black_concrete", "bookshelf", "red_wool", "pearlescent_froglight", "ochre_froglight", "black_concrete", "verdant_froglight"};
        for (int side = -1; side <= 1; side += 2) {
            int wx = side < 0 ? -5 : 4, ix = side < 0 ? -6 : 5;
            for (int z = z0; z <= z1; z++) for (int y = G + 6; y < G + 60; y++) {
                int fy = y - G, col = Math.floorMod(z, 4);
                if (fy % 4 == 0 || col == 0 || col == 3) continue;
                int room = hash(side, y / 4, z / 4) % rooms.length;
                r(wx, y, z, room == 0 || room == 5 ? "black_stained_glass" : "glass");
                r(ix, y, z, rooms[room]);
            }
            // fire escapes and pipes
            for (int y : new int[]{G + 7, G + 11, G + 15, G + 19}) for (int z = 52; z <= 58; z++) {
                if (side > 0) continue;
                r(wx + 1, y, z, "dark_oak_slab[type=top]");
                r(wx + 2, y + 1, z, "iron_bars");
            }
            for (int y = G + 1; y <= G + 40; y++) r(wx - side, y, side < 0 ? 33 : 47, "chain");
        }
        // vertical screens on both walls, and a tall one over the mouth facing you as you come up
        for (int k = 0; k < 4 && !real; k++) HALL.add(SCREENS.size() + k);   // (these four show the lives going on too)
        screen(CZ + 30, G + 4, CX - 5, 9, 14, 'E', MOSAIC, 0xFF1F3D, "");
        screen(CZ + 43, G + 6, CX - 5, 6, 20, 'E', WAVE, 0xB06CFF, "");
        screen(CZ + 34, G + 5, CX + 4, 8, 12, 'W', TEXT, 0xF4F4F2, "RODSQUARE.ONLINE");
        screen(CZ + 46, G + 4, CX + 4, 10, 16, 'W', MOSAIC, 0x00E5FF, "");
        screen(CX - 4, G + 16, CZ + 27, 8, 30, 'S', WAVE, 0xFF1F3D, "");
        // floor: worn asphalt, a gutter in the middle
        for (int dx = -4; dx <= 3; dx++) for (int z = z0; z <= z1; z++) {
            int h = hash(dx, G, z) % 13;
            r(dx, G, z, dx == -1 || dx == 0 ? (z % 2 == 0 ? "polished_blackstone" : "black_concrete") : h == 0 ? "cobbled_deepslate" : h == 1 ? "gray_concrete" : "black_concrete");
        }
        // metro stairs going down to the south; you arrive at the bottom and climb up into the alley
        for (int z = 51; z <= 63; z++) for (int dx = -2; dx <= 2; dx++) {
            int step = Math.min(7, z - 50);   // 1..7 down
            boolean side = Math.abs(dx) == 2;
            for (int y = G - 8; y <= G; y++) {
                String b;
                if (side) b = y >= G - step ? (y == G ? "polished_blackstone_bricks" : "polished_blackstone") : "polished_blackstone";
                else if (y < G - step) b = y == G - step - 1 ? (z >= 58 ? "polished_deepslate" : "polished_blackstone") : "black_concrete";
                else if (y == G - step && z < 58) b = "polished_blackstone_stairs[facing=north]";
                else b = z >= 58 && y == G ? "black_concrete" : "air";
                r(dx, y, z, b);
            }
            if (side && z < 58) for (int y = G + 1; y <= G + 1; y++) r(dx, y, z, "polished_blackstone_wall");
        }
        for (int dx = -2; dx <= 2; dx++) { r(dx, G + 1, 58, "polished_blackstone_wall"); r(dx, G - 8, 63, "polished_blackstone"); }
        for (int z = 58; z <= 63; z++) { r(-2, G - 3, z, "pearlescent_froglight"); r(2, G - 3, z, "pearlescent_froglight"); }
        for (int dx = -1; dx <= 1; dx++) for (int y = G - 7; y <= G - 1; y++) r(dx, y, 64, "polished_blackstone_bricks");
        // a canopy over the stairs with a red line
        for (int z = 50; z <= 57; z++) for (int dx = -2; dx <= 2; dx++) r(dx, G + 4, z, Math.abs(dx) == 2 ? "red_concrete" : "black_stained_glass");
        for (int y = G + 2; y <= G + 3; y++) { r(-2, y, 50, "polished_blackstone_wall"); r(2, y, 50, "polished_blackstone_wall"); r(-2, y, 57, "polished_blackstone_wall"); r(2, y, 57, "polished_blackstone_wall"); }
        // dumpsters, bags, a ladder
        for (int[] d : new int[][]{{-4, 40}, {3, 36}}) for (int k = 0; k < 2; k++) { r(d[0], G + 1, d[1] + k, "green_concrete"); r(d[0], G + 2, d[1] + k, "iron_trapdoor[half=bottom]"); }
        for (int[] b : new int[][]{{-4, 43}, {-3, 43}, {3, 31}, {-4, 30}}) r(b[0], G + 1, b[1], hash(b[0], 0, b[1]) % 2 == 0 ? "black_wool" : "barrel[facing=up]");
        for (int y = G + 1; y <= G + 19; y++) r(-4, y, 59, "ladder[facing=east]");
        // hanging lamps
        for (int z = 31; z <= 63; z += 8) for (int side = -1; side <= 1; side += 2) {
            int x = side < 0 ? -4 : 3, zz = z + (side > 0 ? 4 : 0);
            r(x, G + 6, zz, "chain"); r(x, G + 5, zz, "lantern[hanging=true]");
            if (!real) LAMPS.add(new int[]{CX + x, G + 5, CZ + zz});
        }
        if (!real) {
            for (int z = 31; z <= 60; z += 6) STRINGS.add(new float[]{CX - 4.5f, G + 9 + (z % 4), CZ + z, CX + 4.5f, G + 8 + (z % 3), CZ + z + 2});
            for (int[] m : new int[][]{{-2, 41}, {1, 33}, {2, 47}}) MANHOLES.add(new int[]{CX + m[0], CZ + m[1]});
            DECALS.add(new Decal(CZ + 50, G + 22, CX - 4f, 14f, 2.7f, 'E', "logo", -3f, 0xFF1F3D));
            DECALS.add(new Decal(CZ + 30, G + 24, CX + 4f, 14f, 2.7f, 'W', "logo", 2f, 0xD8C8A8));
            for (int i = 0; i < 4; i++) {
                DECALS.add(new Decal(CZ + 52 + i * 2.6f, G + 1.6f, CX - 4f, 2f, 3f, 'E', "poster", (hash(i, 1, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
                DECALS.add(new Decal(CZ + 58 + i * 2.2f, G + 1.6f, CX + 4f, 2f, 3f, 'W', "poster", (hash(i, 3, 2) % 7 - 3) * 1.5f, 0xFFFFFF));
            }
            DECALS.add(new Decal(CZ + 38, G + 1.2f, CX - 4f, 8f, 1.55f, 'E', "logo", -4f, 0xFFD23F));
        }
        for (int[] m : new int[][]{{-2, 41}, {1, 33}, {2, 47}}) r(m[0], G, m[1], "iron_block");
    }

    // ------------------------------------------------------------------ the square

    /** Lamps in the corners, benches facing the pozo, and the closed PVP door in the north wall. */
    void square() {
        for (int[] c : new int[][]{{-22, -22}, {21, -22}, {-22, 21}, {21, 21}}) {
            for (int y = G + 1; y <= G + 6; y++) r(c[0], y, c[1], "polished_blackstone_wall");
            r(c[0], G + 7, c[1], "sea_lantern");
            if (!real) LAMPS.add(new int[]{CX + c[0], G + 7, CZ + c[1]});
        }
        for (int[] b : new int[][]{{-13, -9, 0}, {12, -9, 0}, {-13, 8, 1}, {12, 8, 1}}) for (int k = 0; k < 3; k++) {   // benches on each side, looking at the pozo
            int x = b[0], z = b[1] + k;
            r(x, G + 1, z, "dark_oak_stairs[facing=" + (x < 0 ? "west" : "east") + "]");
        }
        // PVP: a red frame, red glass, closed
        int px = PVP[0] - CX;
        for (int dx = px - 4; dx <= px + 4; dx++) for (int y = G + 1; y <= G + 8; y++) for (int d = 0; d <= 3; d++) {
            boolean frame = Math.abs(dx - px) == 4 || y == G + 8;
            r(dx, y, -27 - d, frame ? "red_concrete" : d == 3 ? "red_stained_glass" : "air");
        }
        for (int dx = px - 3; dx <= px + 3; dx++) { for (int d = 0; d <= 3; d++) r(dx, G, -27 - d, "red_concrete"); r(dx, G + 7, -30, "light[level=12]"); }
        screen(CX + px - 3, G + 2, CZ - 30, 7, 5, 'S', DEST, 0xFF1F3D, "PVP");
    }

    // ------------------------------------------------------------------ the four ways (0.69)

    /**
     * Out of the square, four ways, each lined with big screens (the lives going on, by turns) and something at its end:
     * north the PVP's second door (closed, as the first), east the market (its counter opens it), west the cinema (one
     * live, chosen by the staff, with its sound), south down the metro's alley the plots' office (its counter opens the
     * city map). Over each way's mouth, on the square's side, its name. Built after everything else: nothing moves.
     */
    void ways() {
        int[] tint = {0xFF1F3D, 0xD8C8A8, 0xFFD23F, 0xF4F4F2, 0x00E5FF};
        int n = 0;
        // the screens: {way, wall (+1 / -1), from, to (distance from the pozo along the way)}, 10 wide, 8 high, over the posters
        int[][] runs = {
            {0, -1, 28, 37}, {0, -1, 40, 49}, {0, -1, 52, 61}, {0, 1, 28, 37}, {0, 1, 40, 49},            // north: the PVP door on the east wall
            {1, 1, 28, 37}, {1, 1, 40, 49}, {1, 1, 52, 61}, {1, -1, 28, 37}, {1, -1, 40, 49},             // east: the market's door on the north wall
            {3, -1, 28, 37}, {3, -1, 40, 49}, {3, -1, 52, 61}, {3, 1, 27, 36}, {3, 1, 37, 46}};           // west: the cinema's door on the south wall
        for (int[] w : runs) {
            int a0 = w[2], a1 = w[3], wd = a1 - a0 + 1, kind = n % 2 == 0 ? WAVE : MOSAIC, rgb = tint[n % tint.length];
            if (!real) { HALL.add(SCREENS.size()); NAMES.put(SCREENS.size(), "PASILLO " + WAYS[w[0]] + " " + (n % 5 + 1)); }
            switch (w[0]) {
                case 0 -> screen(CZ - a1, G + 5, w[1] < 0 ? CX - 7 : CX + 6, wd, 8, w[1] < 0 ? 'E' : 'W', kind, rgb, "");
                case 1 -> screen(CX + a0, G + 5, w[1] < 0 ? CZ - 7 : CZ + 6, wd, 8, w[1] < 0 ? 'S' : 'N', kind, rgb, "");
                default -> screen(CX - a1, G + 5, w[1] < 0 ? CZ - 7 : CZ + 6, wd, 8, w[1] < 0 ? 'S' : 'N', kind, rgb, "");
            }
            n++;
        }
        // over each mouth, on the square's side, where it goes (hung under the ticker's beam)
        named("CAMINO PVP", CX - 5, G + 6, CZ - 27, 10, 4, 'S', DEST, 0xFF1F3D, "PVP");
        named("CAMINO MERCADO", CZ - 5, G + 6, CX + 26, 10, 4, 'W', DEST, 0x00E5FF, "MERCADO");
        named("CAMINO PARCELAS", CX - 4, G + 6, CZ + 26, 8, 4, 'N', DEST, 0xFFD23F, "PARCELAS");
        named("CAMINO CINE", CZ - 5, G + 6, CX - 27, 10, 4, 'E', DEST, 0xF4F4F2, "CINE");
        for (int[] c : new int[][]{{-5, -27}, {4, -27}, {26, -5}, {26, 4}, {-4, 26}, {3, 26}, {-27, -5}, {-27, 4}}) r(c[0], G + 10, c[1], "chain");
        pvpGate();
        market();
        cinema();
        plotsOffice();
    }

    /** The PVP's second door: in the east wall at the end of the north way, red, closed like the first one. */
    void pvpGate() {
        int pz = PVP2[1] - CZ;
        for (int dz = pz - 4; dz <= pz + 4; dz++) for (int y = G + 1; y <= G + 8; y++) for (int d = 0; d <= 3; d++) {
            boolean frame = Math.abs(dz - pz) == 4 || y == G + 8;
            r(6 + d, y, dz, frame ? "red_concrete" : d == 3 ? "red_stained_glass" : "air");
        }
        for (int dz = pz - 3; dz <= pz + 3; dz++) { for (int d = 0; d <= 3; d++) r(6 + d, G, dz, "red_concrete"); r(9, G + 7, dz, "light[level=12]"); }
        named("PVP 2", CZ + pz - 3, G + 2, CX + 9, 7, 5, 'W', DEST, 0xFF1F3D, "PVP");
    }

    /** The market: the ground floor of the tower north of the east way. A door at the way's end, stalls round the walls, the counter in the middle. */
    void market() {
        int x0 = 28, x1 = 63, z0 = -24, z1 = -9;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            r(x, G, z, (x + z) % 2 == 0 ? "polished_andesite" : "smooth_stone");
            for (int y = G + 1; y <= G + 7; y++) r(x, y, z, "air");
            r(x, G + 8, z, Math.floorMod(x, 4) == 2 && Math.floorMod(z, 4) == 1 ? "ochre_froglight" : "dark_oak_planks");
        }
        for (int x = 55; x <= 59; x++) for (int z = -8; z <= -7; z++) for (int y = G + 1; y <= G + 4; y++) r(x, y, z, "air");   // the door
        named("MERCADO PUERTA", CX + 53, G + 5, CZ - 7, 9, 3, 'S', DEST, 0x00E5FF, "MERCADO");
        String[] wool = {"red_wool", "white_wool", "cyan_wool", "yellow_wool"};
        for (int k = 0; k < 7; k++) {   // stalls along the north wall
            int sx = 29 + k * 5;
            for (int x = sx; x <= sx + 3; x++) {
                r(x, G + 1, z0 + 2, "spruce_planks");
                r(x, G + 4, z0 + 1, wool[k % 4]); r(x, G + 4, z0 + 2, wool[k % 4]); r(x, G + 4, z0 + 3, wool[k % 4]);
            }
            r(sx + 1, G + 1, z0, "barrel[facing=south]"); r(sx + 2, G + 3, z0 + 1, "lantern[hanging=true]");
        }
        for (int k = 0; k < 2; k++) {   // and two along the west wall
            int sz = -20 + k * 6;
            for (int z = sz; z <= sz + 3; z++) { r(x0 + 2, G + 1, z, "spruce_planks"); r(x0 + 1, G + 4, z, wool[(k + 1) % 4]); r(x0 + 2, G + 4, z, wool[(k + 1) % 4]); r(x0 + 3, G + 4, z, wool[(k + 1) % 4]); }
        }
        int[] d = MARKET_DESK;   // the counter, facing the door
        for (int x = d[0]; x <= d[1]; x++) { r(x - CX, G + 1, d[3] - CZ, "stripped_dark_oak_wood"); r(x - CX, G, d[3] - CZ + 1, "red_wool"); }
        r(d[0] - CX, G + 2, d[3] - CZ, "lantern"); r(d[1] - CX, G + 2, d[3] - CZ, "lantern");
        named("MERCADO MOSTRADOR", CX + 41, G + 4, CZ - 24, 12, 3, 'S', DEST, 0x00E5FF, "MERCADO");
    }

    /** The cinema: the ground floor of the tower south of the west way. Seats rising to the back, the screen at the east end, dim. */
    void cinema() {
        int x0 = -64, x1 = -29, z0 = 8, z1 = 23;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            r(x, G, z, "black_concrete");
            for (int y = G + 1; y <= G + 12; y++) r(x, y, z, "air");
            r(x, G + 13, z, "black_concrete");
            if (Math.floorMod(x, 6) == 0 && Math.floorMod(z, 7) == 1) r(x, G + 12, z, "light[level=5]");
        }
        for (int x = -54; x <= -50; x++) for (int z = 6; z <= 7; z++) for (int y = G + 1; y <= G + 4; y++) r(x, y, z, "air");   // the door
        named("CINE PUERTA", CX - 57, G + 5, CZ + 6, 10, 3, 'N', DEST, 0xF4F4F2, "CINE");
        for (int x = -57; x <= -48; x++) r(x, G + 8, 6, x % 2 == 0 ? "ochre_froglight" : "black_concrete");   // the marquee's bulbs
        for (int k = 0; k < 8; k++) {   // rows of seats, each a little higher than the one in front
            int rx = -35 - k * 3, h = k / 2;
            for (int x = rx - 2; x <= rx; x++) for (int z = 10; z <= 21; z++) for (int y = G + 1; y <= G + h; y++) r(x, y, z, "black_concrete");
            for (int z = 10; z <= 21; z++) if (z != 15 && z != 16) r(rx, G + h + 1, z, "red_nether_brick_stairs[facing=west]");
            r(rx - 1, G + h + 1, 15, "light[level=7]"); r(rx - 1, G + h + 1, 16, "light[level=7]");   // dim lights down the aisle
        }
        for (int x = -62; x <= -33; x++) { r(x, G, 15, "red_concrete"); r(x, G, 16, "red_concrete"); }   // the aisle
        CINE_SCREEN = real ? CINE_SCREEN : SCREENS.size();
        named("CINE PANTALLA", CZ + 9, G + 3, CX - 29, 14, 8, 'W', DEST, 0x9A9A96, "SIN FUNCIÓN");
    }

    /** The plots' office: by the top of the metro's stairs, in the tower east of the alley. A desk with the city map. */
    void plotsOffice() {
        int x0 = 6, x1 = 20, z0 = 40, z1 = 56;
        for (int x = x0; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean wall = x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
            for (int y = G + 1; y <= G + 5; y++) r(x, y, z, wall ? "smooth_quartz" : "air");
            r(x, G, z, (x + z) % 2 == 0 ? "polished_andesite" : "smooth_stone");
            r(x, G + 6, z, !wall && Math.floorMod(x, 3) == 1 && Math.floorMod(z, 3) == 1 ? "pearlescent_froglight" : "smooth_quartz");
        }
        for (int z = 46; z <= 50; z++) for (int x = 4; x <= 5; x++) for (int y = G + 1; y <= G + 3; y++) r(x, y, z, "air");   // the door, under the alley's screen
        int[] d = PLOTS_DESK;
        for (int x = d[0]; x <= d[1]; x++) r(x - CX, G + 1, d[3] - CZ, "cartography_table");
        r(d[0] - CX - 1, G + 1, d[3] - CZ, "lantern"); r(d[1] - CX + 1, G + 1, d[3] - CZ, "lantern");
        named("PARCELAS OFICINA", CZ + 43, G + 2, CX + 20, 10, 3, 'W', DEST, 0xFFD23F, "PARCELAS");
        for (int[] t : new int[][]{{8, 42}, {8, 54}}) { r(t[0], G + 1, t[1], "decorated_pot"); r(t[0], G + 2, t[1], "azalea_leaves[persistent=true]"); }
    }

    // ------------------------------------------------------------------ the intro shaft (lobby dimension)

    /** The intro: a deep liminal shaft you fall down when you join, in the lobby dimension far from the rooms. */
    public static final int SHAFT_X = 0, SHAFT_Z = 6600, SHAFT_TOP = 214, SHAFT_BOTTOM = 94;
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
