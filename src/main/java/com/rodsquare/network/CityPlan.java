package com.rodsquare.network;

import java.util.ArrayList;
import java.util.List;

/**
 * The centre of the city and its four corridors, as pure data (no Minecraft classes): the server builds it, the client
 * reads the screen list to animate the billboards and light the streets, and tools/preview can render it offline.
 *
 * 0.71, idea 1 "ciudad de neón": always night; the square in dark tiles with the lift in the middle, four giant
 * screens over the four corridors' mouths and the ticker under them; the eight black blocks around it (four towers with
 * flats, four lower wings), few windows lit, neon round the roofs. Out of each side a corridor to the city around: big
 * screens on both walls (the lives going on show there), a small light under each, thin bright lamp posts, a black road
 * between dark sidewalks. The PVP's two doors stay closed.
 */
public final class CityPlan {
    public interface Sink { void set(int x, int y, int z, String state); }

    /** The city world (Plots): lot grid origin z and ground height. */
    public static final int OZ = -4000, G = 63;
    /** The pozo, centre of the four central blocks (the crossing of their inner streets). */
    public static final int CX = -4, CZ = OZ - 4;
    /** Square half size, pozo radius and depth. */
    public static final int PL = 26, POZO_R = 3, POZO_DEPTH = 90;
    /** (Where the metro stairs used to leave you: unused since the lift brings everyone.) */
    public static final double SPAWN_X = CX + 0.5, SPAWN_Y = G + 1, SPAWN_Z = CZ + 8.5;
    public static final int[] RGB = {0xD8C8A8, 0xFF1F3D, 0xFFD23F};   // palette: hueso POZO, rojo PVP, obra CASAS

    /** The four corridors out of the square, by where they go: north, east, south, west. */
    public static final String[] WAYS = {"N", "E", "S", "O"};
    /** The neon round the buildings' roofs: the reference's green. */
    public static final int NEON = 0x53FC18;
    /** Along a corridor (v, from the pozo out): it ends at the centre's edge, where the city's streets are. */
    public static final int EDGE = 67;

    /** The screens down the corridors: they show the lives going on, by turns; with none, their own animation or the admin's image. */
    public static final java.util.Set<Integer> HALL = new java.util.LinkedHashSet<>();

    // ------------------------------------------------------------------ the corridors' own frame

    /** A corridor's point (across u, right-handed looking out; along v, out from the pozo) as dx, dz from the pozo. The grid is symmetric about -0.5. */
    static int ldx(int d, int u, int v) { return switch (d) { case 0 -> u; case 1 -> v; case 2 -> -u - 1; default -> -v - 1; }; }
    static int ldz(int d, int u, int v) { return switch (d) { case 0 -> -v - 1; case 1 -> u; case 2 -> v; default -> -u - 1; }; }
    /** A box of corridor d in the world: x0, z0, x1, z1 (absolute). */
    static int[] lbox(int d, int u0, int v0, int u1, int v1) {
        int ax = ldx(d, u0, v0), bx = ldx(d, u1, v1), az = ldz(d, u0, v0), bz = ldz(d, u1, v1);
        return new int[]{CX + Math.min(ax, bx), CZ + Math.min(az, bz), CX + Math.max(ax, bx), CZ + Math.max(az, bz)};
    }
    /** Which way a face of corridor d looks: 0 back to the square, 1 out, 2 to the right (+u), 3 to the left. */
    static char face(int d, int look) { return (look == 0 ? "SWNE" : look == 1 ? "NESW" : look == 2 ? "ESWN" : "WNES").charAt(d); }
    static String dirName(char f) { return switch (f) { case 'S' -> "south"; case 'N' -> "north"; case 'E' -> "east"; default -> "west"; }; }
    /** The closed PVP door in the square's north wall (centre x, z of that wall), and the second one near the end of its corridor (the middle of its doorway, which looks west). */
    public static final int[] PVP = {CX - 16, CZ - 27}, PVP2 = {CX + 6, CZ - 57};

    /** The square and its corridors: who is in here gets the small pictures of the lives for the screens. */
    public static boolean inWays(double x, double y, double z) { return Math.abs(x - CX - 0.5) <= 70 && Math.abs(z - CZ - 0.5) <= 70 && y > G - 12 && y < G + 60; }
    public static boolean in(int[] box, double x, double y, double z) { return x >= box[0] && x < box[2] + 1 && z >= box[1] && z < box[3] + 1 && y > G - 1 && y < G + 14; }
    /** Textured decals (posters, graffiti) on walls; face like screens. (None since 0.70.) */
    public record Decal(float x0, float y0, float plane, float w, float h, char face, String tex, float rot, int rgb) {}
    public static final List<Decal> DECALS = new ArrayList<>();
    public static final List<int[]> MANHOLES = new ArrayList<>();
    /** Every building (x0, z0, x1, z1, top y, neon colour), for the client's neon outlines and the plots' map. */
    public static final List<int[]> TOWERS = new ArrayList<>();
    /** Strings of bulbs: x0,y0,z0, x1,y1,z1. (None since 0.70.) */
    public static final List<float[]> STRINGS = new ArrayList<>();
    /** Lit shaft windows of the intro (x, y, z, inward dx, inward dz) and lamp heads, for the client's glows. */
    public static final List<int[]> GLOWS = new ArrayList<>();
    public static final List<int[]> LAMPS = new ArrayList<>();
    /** The small lights in the corridors' walls, under the screens: x, y, z and the way they look (dx, dz). */
    public static final List<int[]> SPOTS = new ArrayList<>();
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

    /** The whole centre. keepFlat: the top flat is there already (with what its owner did in it): it is not touched. */
    public static void build(Sink sink) { build(sink, false); }
    public static void build(Sink sink, boolean keepFlat) { CityPlan c = new CityPlan(sink); c.keepFlat = keepFlat; c.build(true); }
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

    boolean real, keepFlat;
    void build(boolean real) {
        this.real = real;
        if (!real) { SCREENS.clear(); BEACONS.clear(); SEARCHLIGHTS.clear(); DECALS.clear(); MANHOLES.clear(); TOWERS.clear(); STRINGS.clear(); GLOWS.clear(); LAMPS.clear(); SPOTS.clear(); RINGS.clear(); NAMES.clear(); HALL.clear(); }
        giants();      // first: the four giant screens are numbers 0-3 and the ticker 4-7, as before (the admin's pictures on them stay)
        ground();
        towers();
        pozo();
        square();
        hall();
        if (!keepFlat) flatTop();
        for (int d = 0; d < 4; d++) corridor(d);
        pvpGate();
        outer();
        if (!real) shaft();   // only its glow list: the shaft itself is built in the lobby dimension
    }

    void set(int x, int y, int z, String st) { if (real) s.set(x, y, z, st.contains(":") ? st : "minecraft:" + st); }
    /** Relative to the pozo. */
    void r(int dx, int y, int dz, String st) { set(CX + dx, y, CZ + dz, st); }
    void fill(int dx0, int y0, int dz0, int dx1, int y1, int dz1, String st) {
        if (!real) return;
        for (int x = dx0; x <= dx1; x++) for (int y = y0; y <= y1; y++) for (int z = dz0; z <= dz1; z++) r(x, y, z, st);
    }
    /** In corridor d's frame. */
    void l(int d, int u, int y, int v, String st) { r(ldx(d, u, v), y, ldz(d, u, v), st); }
    void lfill(int d, int u0, int y0, int v0, int u1, int y1, int v1, String st) {
        if (!real) return;
        for (int u = Math.min(u0, u1); u <= Math.max(u0, u1); u++) for (int v = Math.min(v0, v1); v <= Math.max(v0, v1); v++) for (int y = y0; y <= y1; y++) l(d, u, y, v, st);
    }
    void screen(int x0, int y0, int z0, int w, int h, char face, int kind, int rgb, String text) {
        if (!real) SCREENS.add(new Screen(x0, y0, z0, w, h, face, kind, rgb, text));
        // dark backing panel so the light reads as a screen
        if (face == 'S' || face == 'N') for (int x = x0; x < x0 + w; x++) for (int y = y0; y < y0 + h; y++) set(x, y, z0, "black_concrete");
        else for (int z = x0; z < x0 + w; z++) for (int y = y0; y < y0 + h; y++) set(z0, y, z, "black_concrete");   // for E/W: z0 is the x plane, x0 the z start
    }
    /**
     * A screen in corridor d's frame: look 0/1 (back to the square / out) on the plane v = plane from u = a0 to a1; look 2/3
     * (right / left) on the plane u = plane from v = a0 to a1. name: what the admin sees (null: what it is).
     */
    void lscreen(String name, int d, int look, int a0, int a1, int plane, int y0, int h, int kind, int rgb, String text) {
        int ua = look <= 1 ? a0 : plane, ub = look <= 1 ? a1 : plane, va = look <= 1 ? plane : a0, vb = look <= 1 ? plane : a1;
        int xa = ldx(d, ua, va), za = ldz(d, ua, va), xb = ldx(d, ub, vb), zb = ldz(d, ub, vb);
        char f = face(d, look);
        if (name != null && !real) NAMES.put(SCREENS.size(), name);
        if (f == 'S' || f == 'N') screen(CX + Math.min(xa, xb), y0, CZ + za, Math.abs(xb - xa) + 1, h, f, kind, rgb, text);
        else screen(CZ + Math.min(za, zb), y0, CX + xa, Math.abs(zb - za) + 1, h, f, kind, rgb, text);
    }
    static int hash(int a, int b, int c) { int h = a * 73856093 ^ b * 19349663 ^ c * 83492791; return Math.abs(h ^ (h >>> 13)); }

    /** A street lamp, as in the reference: a thin bright post with a light on top; its glow for the client. */
    void lamp(int dx, int dz) {
        for (int y = G + 1; y <= G + 3; y++) r(dx, y, dz, "end_rod[facing=up]");   // a thin bright post, a tube of light
        r(dx, G + 4, dz, "ochre_froglight");
        if (!real) LAMPS.add(new int[]{CX + dx, G + 4, CZ + dz});
    }

    // ------------------------------------------------------------------ the giant screens (numbers 0-7, as always)

    /** The four giant screens closing the square, over the corridors' mouths, and the ticker's four LED lines under them. */
    void giants() {
        screen(CX - 24, G + 16, CZ - 27, 48, 28, 'S', MOSAIC, 0xFF1F3D, "");
        screen(CX - 24, G + 16, CZ + 26, 48, 28, 'N', WAVE, 0xD8C8A8, "");
        screen(CZ - 24, G + 16, CX - 27, 48, 28, 'E', WAVE, 0xFF1F3D, "");
        screen(CZ - 24, G + 16, CX + 26, 48, 28, 'W', MOSAIC, 0xF4F4F2, "");
        screen(CX - 24, G + 11, CZ - 27, 48, 4, 'S', TEXT, 0xF4F4F2, "RODSQUARE.ONLINE");
        screen(CX - 24, G + 11, CZ + 26, 48, 4, 'N', TEXT, 0xFF1F3D, "NETWORK");
        screen(CZ - 24, G + 11, CX - 27, 48, 4, 'E', TEXT, 0xFFD23F, "DIAMANTES  >  TU CASA  >  MÁS GRANDE");
        screen(CZ - 24, G + 11, CX + 26, 48, 4, 'W', TEXT, 0xD8C8A8, "SUBÍ  ·  VOLVÉ  ·  GUARDÁ");
    }

    // ------------------------------------------------------------------ ground

    /** The four central blocks' ground (0.71, neon): the square in dark tiles, a slow checker, the red ring round the lift; black under the buildings. The corridors lay their own. */
    void ground() {
        for (int dx = -68; dx <= 67; dx++) for (int dz = -68; dz <= 67; dz++) {
            int ring = Math.max(Math.abs(dx), Math.abs(dz)), sq = Math.max(dx < 0 ? -dx - 1 : dx, dz < 0 ? -dz - 1 : dz);
            String tile = (Math.floorDiv(dx, 4) + Math.floorDiv(dz, 4)) % 2 == 0 ? "polished_blackstone" : "polished_deepslate";
            r(dx, G, dz, sq > PL - 1 ? "black_concrete" : ring == POZO_R + 1 ? "red_concrete" : ring <= POZO_R + 3 ? "black_concrete" : tile);
            r(dx, G - 1, dz, "black_concrete");
        }
    }

    // ------------------------------------------------------------------ the towers round the square

    static final int[][] MASSES = {   // dx0, dz0, dx1, dz1, top above G, the corridor it lines (-1: a tower with flats)
        {-66, -66, -7, -27, 136, -1}, {-66, -26, -27, -7, 56, 3},   // (0.72: the four towers the same height, the four wings too)
        {6, -66, 65, -27, 136, -1}, {26, -26, 65, -7, 56, 1},
        {-66, 26, -7, 65, 136, -1}, {-66, 6, -27, 25, 56, 3},
        {6, 26, 65, 65, 136, -1}, {26, 6, 65, 25, 56, 1},
        // 0.72: four towers of flats out in the lots, one in each diagonal block next to the centre (on four lots nobody had), looking at it
        {-107, -139, -78, -110, 96, -2}, {77, -139, 106, -110, 96, -2}, {-107, 109, -78, 138, 96, -2}, {77, 109, 106, 138, 96, -2}};
    /** The lots the four outer towers stand on (i0, j0: each takes that lot and the next in i and in j): not for sale. */
    public static final int[][] TOWER_LOTS = {{-6, -8}, {4, -8}, {-6, 6}, {4, 6}};

    /** Where a fin goes along a face from a0 to a1: every 4 counted from both ends, so every face is its own mirror. */
    public static boolean fin(int a, int a0, int a1) { return Math.min(a - a0, a1 - a) % 4 == 0; }
    static boolean inOther(int[] m, int x, int z, int y) {
        for (int[] o : MASSES) if (o != m && x >= o[0] && x <= o[2] && z >= o[1] && z <= o[3] && y <= G + o[4]) return true;
        return false;
    }
    /**
     * A tower (or a wing), 0.72, the same on its four faces and the four of each kind alike: a base with pilasters, a
     * line of light at G+15, a body of stone fins with dark glass between (strips of it lit from inside; from G+48 the
     * fins stand one block out), and a crown set back three blocks; neon round the body's top and round the crown.
     * The tower with the top flat, when it is kept (keepFlat), ends under it as before.
     */
    void mass(int[] m) {
        int x0 = m[0], z0 = m[1], x1 = m[2], z1 = m[3], top = m[4], way = m[5];
        boolean keep = keepFlat && x0 == 6 && z0 == -66;
        int body = keep ? FLAT_Y - 1 : G + top - 8;
        if (!real) {
            if (keep) TOWERS.add(new int[]{CX + x0, CZ + z0, CX + x1, CZ + z1, G + top, NEON});
            else { TOWERS.add(new int[]{CX + x0, CZ + z0, CX + x1, CZ + z1, body, NEON}); TOWERS.add(new int[]{CX + x0 + 3, CZ + z0 + 3, CX + x1 - 3, CZ + z1 - 3, G + top, NEON}); }
            if (way < 0) BEACONS.add(new int[]{CX + (x0 + x1) / 2, G + top + 1, CZ + (z0 + z1) / 2});
            return;
        }
        if (way < 0 && !keep) r((x0 + x1) / 2, G + top + 1, (z0 + z1) / 2, "redstone_lamp");
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int dxe = Math.min(x - x0, x1 - x), dze = Math.min(z - z0, z1 - z), d = Math.min(dxe, dze);
            if (d > 1) { if (!keep) r(x, body, z, "black_concrete"); continue; }
            boolean xface = dxe < dze, corner = dxe == dze;
            int i = xface ? z - z0 : x - x0, n = xface ? z1 - z0 : x1 - x0, mi = Math.min(i, n - i);
            int h = hash(mi / 4, xface ? 1 : 2, top), y0 = G + 20 + h / 10 % Math.max(1, body - G - 50), len = 10 + h / 1000 % 17;
            boolean on = h % 10 < 3, f4 = corner || mi % 4 == 0;
            for (int y = G + 1; y <= body; y++) {
                String b;
                if (d == 1) b = y > G + 15 && !f4 && on && y >= y0 && y < y0 + len && (y - G) % 4 != 3 ? "ochre_froglight" : "black_concrete";
                else if (y < G + 15) b = corner || mi % 6 == 0 ? "polished_blackstone_bricks" : y == G + 1 || y == G + 14 ? "polished_blackstone" : "black_concrete";
                else if (y == G + 15) b = "pearlescent_froglight";
                else b = f4 ? "polished_deepslate" : "gray_stained_glass";
                r(x, y, z, b);
                if (d == 0 && f4 && !corner && y >= G + 48 && y < body) {   // the fin, one block out (never into the building next door)
                    int px = xface ? (x == x0 ? x - 1 : x + 1) : x, pz = xface ? z : (z == z0 ? z - 1 : z + 1);
                    if (!inOther(m, px, pz, y)) r(px, y, pz, "polished_deepslate");
                }
                if (d == 0 && !f4 && mi % 8 == 2 && (y - G) % 10 == 0 && y >= G + 50 && y < body) {   // a little light on the face, so the fins read at night
                    int px = xface ? (x == x0 ? x - 1 : x + 1) : x, pz = xface ? z : (z == z0 ? z - 1 : z + 1);
                    if (!inOther(m, px, pz, y)) r(px, y, pz, "light[level=8]");
                }
            }
        }
        if (keep) return;
        int a0 = x0 + 3, b0 = z0 + 3, a1 = x1 - 3, b1 = z1 - 3;   // the crown
        for (int x = a0; x <= a1; x++) for (int z = b0; z <= b1; z++) {
            boolean edge = x == a0 || x == a1 || z == b0 || z == b1;
            if (!edge) { r(x, G + top, z, "black_concrete"); continue; }
            boolean f4 = (x == a0 || x == a1) && (z == b0 || z == b1) || (x == a0 || x == a1 ? fin(z, b0, b1) : fin(x, a0, a1));
            for (int y = body + 1; y <= G + top; y++) r(x, y, z, y == G + top ? "black_concrete" : f4 ? "polished_deepslate" : "gray_stained_glass");
        }
    }

    /** The flat at the top of the tallest tower, and the hall at its foot with the private lift: where its floor is, and the lift's pad (x, z; both floors). */
    public static final int FLAT_Y = G + 127, LIFT_X = CX + 21, LIFT_Z = CZ - 46, HALL_X = CX + 21, HALL_Z = CZ - 40;

    /**
     * The first flat: the whole top floor of the tallest tower, glass on its four sides, the city below; laid out and lit, for its
     * owner to finish. Built only where it is not there yet: the one in the city is its owner's to change.
     */
    void flatTop() {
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
            boolean rib = (x == x0 || x == x1) && (z == z0 || z == z1) || (z == z0 || z == z1 ? fin(x, x0, x1) : fin(z, z0, z1));   // (the tower's fins go on through the flat)
            if (edge) { for (int h = y; h <= f + 6; h++) r(x, h, z, rib ? "polished_deepslate" : "glass"); continue; }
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

    /** A flat with nothing in it (the outer towers'): glass all round between the fins, a floor, a lit ceiling, the pad in the middle. */
    void bare(int x0, int z0, int x1, int z1, int fy) {
        int f = G + fy, c = f + 7;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            boolean rib = (x == x0 || x == x1) && (z == z0 || z == z1) || (z == z0 || z == z1 ? fin(x, x0, x1) : fin(z, z0, z1));
            for (int h = f + 1; h <= f + 6; h++) r(x, h, z, edge ? (rib ? "polished_deepslate" : "glass") : "air");
            if (!edge) { r(x, f, z, "smooth_quartz"); r(x, c, z, Math.floorMod(x - x0, 5) == 2 && Math.floorMod(z - z0, 5) == 2 ? "pearlescent_froglight" : "smooth_quartz"); }
        }
        int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) r(cx + dx, f, cz + dz, dx == 0 && dz == 0 ? "sea_lantern" : "red_concrete");
    }

    /** The four outer towers: on each of the two faces that look at the centre, a screen with the lives going on. */
    void outer() {
        String[] nm = {"NO", "NE", "SO", "SE"};
        for (int t = 8; t < 12; t++) {
            int[] m = MASSES[t];
            boolean w = m[0] < 0, n = m[1] < 0;
            if (!real) { HALL.add(SCREENS.size()); HALL.add(SCREENS.size() + 1); }
            named("TORRE " + nm[t - 8] + " 1", CZ + (m[1] + m[3]) / 2 - 7, G + 18, CX + (w ? m[2] : m[0]), 16, 9, w ? 'E' : 'W', WAVE, TINT[t % 5], "");
            named("TORRE " + nm[t - 8] + " 2", CX + (m[0] + m[2]) / 2 - 7, G + 18, CZ + (n ? m[3] : m[1]), 16, 9, n ? 'S' : 'N', MOSAIC, TINT[(t + 2) % 5], "");
        }
    }

    void towers() {
        for (int[] m : MASSES) mass(m);
        if (real) for (Apartments.Apt a : Apartments.ALL) {
            int[] m = MASSES[Apartments.TOWER[a.tower()]];
            if (m[5] == -2) bare(m[0], m[1], m[2], m[3], a.y() - G); else apartment(m[0], m[1], m[2], m[3], a.y() - G);
        }
        if (!real) for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)   // a searchlight on each of the four
            SEARCHLIGHTS.add(new int[]{CX + (sx < 0 ? -37 : 36), G + 137, CZ + (sz < 0 ? -47 : 46)});
        // bridges over the four mouths carry the giant screens; under them, a row of small lights
        fill(-6, G + 15, -28, 5, G + 46, -27, "black_concrete");
        fill(-6, G + 15, 26, 5, G + 46, 27, "black_concrete");
        fill(-28, G + 15, -6, -27, G + 46, 5, "black_concrete");
        fill(26, G + 15, -6, 27, G + 46, 5, "black_concrete");
        for (int[] u : new int[][]{{-6, -28, 5, -27}, {-6, 26, 5, 27}, {-28, -6, -27, 5}, {26, -6, 27, 5}})
            for (int x = u[0]; x <= u[2]; x++) for (int z = u[1]; z <= u[3]; z++) r(x, G + 15, z, Math.floorMod(u[2] - u[0] > 2 ? x : z, 3) == 1 ? "ochre_froglight" : "black_concrete");
    }

    // ------------------------------------------------------------------ the square

    /** Lamps round the lift and in the corners, benches looking at the pozo, the lift's name on its roof, the closed PVP door. */
    void square() {
        for (int[] c : new int[][]{{-18, -6}, {-18, 5}, {17, -6}, {17, 5}, {-6, -18}, {5, -18}, {-6, 17}, {5, 17}, {-22, -22}, {-22, 21}, {21, 21}}) lamp(c[0], c[1]);   // (none at 21,-22: the hall's door is there)
        for (int[] b : new int[][]{{-13, -9}, {12, -9}, {-13, 8}, {12, 8}}) for (int k = 0; k < 3; k++) r(b[0], G + 1, b[1] + k, "polished_blackstone_stairs[facing=" + (b[0] < 0 ? "west" : "east") + "]");
        // over the lift's doors, on its tube: four screens with the lives going on (with none, their words)
        if (!real) for (int k = 0; k < 4; k++) HALL.add(SCREENS.size() + k);
        named("ASCENSOR S", CX - 3, G + 6, CZ + 3, 7, 4, 'S', TEXT, 0xFF1F3D, "ARRIBA  ·  ASCENSOR");
        named("ASCENSOR N", CX - 3, G + 6, CZ - 3, 7, 4, 'N', TEXT, 0xF4F4F2, "NETWORK");
        named("ASCENSOR E", CZ - 3, G + 6, CX + 3, 7, 4, 'E', TEXT, 0xFFD23F, "SUBÍ  ·  JUNTÁ  ·  VOLVÉ");
        named("ASCENSOR O", CZ - 3, G + 6, CX - 3, 7, 4, 'W', TEXT, 0xD8C8A8, "RODSQUARE.ONLINE");
        // PVP: a red frame in the north wall, red glass, closed (as always)
        int px = PVP[0] - CX;
        for (int dx = px - 4; dx <= px + 4; dx++) for (int y = G + 1; y <= G + 8; y++) for (int k = 0; k <= 3; k++) {
            boolean frame = Math.abs(dx - px) == 4 || y == G + 8;
            r(dx, y, -27 - k, frame ? "red_concrete" : k == 3 ? "red_stained_glass" : "air");
        }
        for (int dx = px - 3; dx <= px + 3; dx++) { for (int k = 0; k <= 3; k++) r(dx, G, -27 - k, "red_concrete"); r(dx, G + 7, -30, "light[level=12]"); }
        named("PVP PLAZA", CX + px - 3, G + 2, CZ - 30, 7, 5, 'S', DEST, 0xFF1F3D, "PVP");
    }

    /**
     * The hall at the foot of the tallest tower, facing the square, with the private lift up to the flat. Outside: the
     * tower's front with clear glass; inside: warm, a light stone floor, dark walls with wooden slats, a waterfall each side of the lift.
     */
    void hall() {
        if (!real) return;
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

    // ------------------------------------------------------------------ the four corridors (0.70: as in the reference)

    static final int[] TINT = {0xFF1F3D, 0xD8C8A8, 0xFFD23F, 0xF4F4F2, 0x00E5FF};
    /** The live screens down each corridor, on the towers' walls: {side (-1 left, 1 right), from, to} along it (the PVP's door is on the north one's right, 52-60). */
    static final int[][][] SLOTS = {
        {{-1, 28, 39}, {-1, 41, 52}, {-1, 54, 65}, {1, 28, 39}, {1, 40, 49}},
        {{-1, 28, 39}, {-1, 41, 52}, {-1, 54, 65}, {1, 28, 39}, {1, 41, 52}, {1, 54, 65}},
        {{-1, 28, 39}, {-1, 41, 52}, {-1, 54, 65}, {1, 28, 39}, {1, 41, 52}, {1, 54, 65}},
        {{-1, 28, 39}, {-1, 41, 52}, {-1, 54, 65}, {1, 28, 39}, {1, 41, 52}, {1, 54, 65}}};

    /**
     * Corridor d, from the square to the city's streets, as in the reference: a black road between dark sidewalks,
     * thin bright lamp posts on the sidewalks' edge in pairs, and on both walls big screens, a small light under each.
     */
    void corridor(int d) {
        if (real) for (int v = PL; v <= EDGE; v++) for (int u = -6; u <= 5; u++) {
            l(d, u, G, v, u < -3 || u > 2 ? "polished_blackstone" : "black_concrete");
            l(d, u, G - 1, v, "black_concrete");
        }
        for (int v = 32; v <= 56; v += 12) for (int side = -1; side <= 1; side += 2) {   // (none right in front of the PVP's door)
            if (d == 0 && side > 0 && v >= 50 && v <= 62) continue;
            int u = side < 0 ? -4 : 3;
            lamp(ldx(d, u, v), ldz(d, u, v));
        }
        int n = 0;
        for (int[] sl : SLOTS[d]) {
            int uf = sl[0] < 0 ? -7 : 6, vm = (sl[1] + sl[2]) / 2, side = sl[0] < 0 ? 1 : -1;
            l(d, uf, G + 3, vm, "ochre_froglight");   // the small light under it, looking across the corridor
            if (!real) SPOTS.add(new int[]{CX + ldx(d, uf, vm), G + 3, CZ + ldz(d, uf, vm), side * (ldx(d, 1, 0) - ldx(d, 0, 0)), side * (ldz(d, 1, 0) - ldz(d, 0, 0))});
            if (!real) HALL.add(SCREENS.size());
            lscreen("PASILLO " + WAYS[d] + " " + ++n, d, sl[0] < 0 ? 2 : 3, sl[1], sl[2], uf, G + 5, 7, n % 2 == 0 ? MOSAIC : WAVE, TINT[(n + d) % 5], "");
        }
    }

    /** The PVP's second door: in the east wall near the end of its corridor, red, closed like the first one. */
    void pvpGate() {
        int pz = PVP2[1] - CZ;
        for (int dz = pz - 4; dz <= pz + 4; dz++) for (int y = G + 1; y <= G + 8; y++) for (int d = 0; d <= 3; d++) {
            boolean frame = Math.abs(dz - pz) == 4 || y == G + 8;
            r(6 + d, y, dz, frame ? "red_concrete" : d == 3 ? "red_stained_glass" : "air");
        }
        for (int dz = pz - 3; dz <= pz + 3; dz++) { for (int d = 0; d <= 3; d++) r(6 + d, G, dz, "red_concrete"); r(9, G + 7, dz, "light[level=12]"); }
        named("PVP 2", CZ + pz - 3, G + 2, CX + 9, 7, 5, 'W', DEST, 0xFF1F3D, "PVP");
    }

    // ------------------------------------------------------------------ the pozo

    /** A square black shaft with red rings every ten blocks and a black floor far below; on top, the lift cage. */
    void pozo() {
        // 0.72: the hole is gone (filled), the lift goes UP a glass tube with a line of light up each corner
        for (int dx = -POZO_R - 1; dx <= POZO_R + 1; dx++) for (int dz = -POZO_R - 1; dz <= POZO_R + 1; dz++) {
            boolean wall = Math.max(Math.abs(dx), Math.abs(dz)) == POZO_R + 1;
            if (!wall) for (int y = G - POZO_DEPTH; y < G; y++) r(dx, y, dz, "black_concrete");
        }
        // the cabin's place: a floor, four posts, the gate line around it (the server opens and shuts it), its computer on the north side
        for (int dx = -POZO_R; dx <= POZO_R; dx++) for (int dz = -POZO_R; dz <= POZO_R; dz++) {
            boolean edge = Math.max(Math.abs(dx), Math.abs(dz)) == POZO_R, corner = Math.abs(dx) == POZO_R && Math.abs(dz) == POZO_R;
            r(dx, G, dz, edge ? "polished_blackstone" : (dx + dz) % 2 == 0 ? "smooth_stone" : "polished_andesite");
            for (int y = G + 1; y <= G + 4; y++) r(dx, y, dz, corner ? "end_rod[facing=up]" : "air");
            for (int y = G + 5; y <= TUBE; y++)
                r(dx, y, dz, corner ? "end_rod[facing=up]" : edge ? ((y - G) % 10 == 5 ? "red_stained_glass" : "glass") : "air");
            if (edge) r(dx, TUBE + 1, dz, "red_concrete");
        }
        if (!real) for (int y = G + 5; y <= TUBE; y += 10) RINGS.add(y);
        r(0, G + 1, -POZO_R, "polished_blackstone");
        r(0, G + 2, -POZO_R, "network:computer[facing=south,lit=true]");
    }
    /** The top of the lift's tube. */
    public static final int TUBE = G + 64;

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
