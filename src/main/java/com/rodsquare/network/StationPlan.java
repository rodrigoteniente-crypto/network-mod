package com.rodsquare.network;

/**
 * The lobby station as pure data: no Minecraft classes, so the exact same plan can be built on the server
 * and rendered offline by the preview tool (tools/preview). Blocks are vanilla block-state strings.
 */
public final class StationPlan {
    public interface Sink { void set(int x, int y, int z, String state); }

    public static final int OZ = 4000, FLOOR = 64, PW = 2, PH = 5, TRACK_Z = OZ + 9, X0 = -31, X1 = 31, WALL = 12;
    /** Glass portal booths on the island platform: left MUNDO, middle PVP, right PARCELAS. */
    public static final int[][] PORTALS = {{-16, OZ - 2}, {0, OZ - 2}, {16, OZ - 2}};
    public static final String[] LINE = {"lime_concrete", "red_concrete", "yellow_concrete"};
    public static final double SPAWN_X = 0.5, SPAWN_Z = OZ + 4.5;

    final Sink s;
    StationPlan(Sink s) { this.s = s; }

    /** Island platform between two tracks under a white vault with red ribs (reference: modern metro). */
    public static void build(Sink sink) {
        StationPlan p = new StationPlan(sink);
        p.vault(); p.tracks(); p.platform(); p.columns();
        for (int i = 0; i < 3; i++) p.booth(i);
        p.lines(); p.ends();
    }

    void set(int x, int y, int z, String st) { s.set(x, y, z, st.contains(":") ? st : "minecraft:" + st); }
    void fill(int x0, int y0, int z0, int x1, int y1, int z1, String st) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, st);
    }

    /** Height of the vault at a given z offset from the center line. */
    static int top(int dz) { return FLOOR + 5 + (int) Math.round(5 * Math.sqrt(Math.max(0, 1 - (dz / 12.5) * (dz / 12.5)))); }
    static boolean rib(int x) { return Math.floorMod(x, 8) == 0; }

    void vault() {
        fill(X0 - 2, FLOOR - 4, OZ - WALL - 2, X1 + 2, FLOOR + 12, OZ + WALL + 2, "black_concrete");
        for (int x = X0; x <= X1; x++) for (int dz = -WALL + 1; dz <= WALL - 1; dz++) {
            int t = top(dz), z = OZ + dz;
            for (int y = FLOOR + 1; y < t; y++) set(x, y, z, "air");
            String c = rib(x) ? "red_concrete" : Math.abs(dz) <= 2 ? "light_gray_concrete" : Math.abs(dz) == 3 || Math.abs(dz) == 8 ? "sea_lantern" : "white_concrete";
            set(x, t, z, c);
            if (rib(x) && Math.abs(dz) > 2) set(x, t - 1, z, "red_concrete");   // ribs hang a bit below the shell
        }
        for (int x = X0; x <= X1; x++) for (int side = -1; side <= 1; side += 2) {
            int z = OZ + side * WALL;
            for (int y = FLOOR - 1; y <= FLOOR + 4; y++) set(x, y, z, y == FLOOR + 2 ? "red_concrete" : "black_concrete");
            set(x, FLOOR + 5, z, "sea_lantern");                                     // fluorescent line along the track wall
            for (int y = FLOOR + 6; y <= top(side * (WALL - 1)); y++) set(x, y, z, "white_concrete");
        }
        for (int x = X0 + 3; x <= X1; x += 6) for (int dz = -10; dz <= 10; dz += 4) set(x, FLOOR + 5, OZ + dz, "light");
        fill(-22, FLOOR + 3, OZ - WALL, -10, FLOOR + 4, OZ - WALL, "white_concrete");     // station name board (neon text on top)
    }

    /** Two track trenches; the south one runs through a long tunnel for the train. */
    void tracks() {
        for (int side = -1; side <= 1; side += 2) {
            int lo = side < 0 ? -50 : -140, hi = side < 0 ? 50 : 190;
            for (int x = lo; x <= hi; x++) {
                boolean inStation = x >= X0 && x <= X1;
                for (int dz = 7; dz <= 11; dz++) {
                    int z = OZ + side * dz;
                    set(x, FLOOR - 2, z, "gravel");
                    if (dz >= 8 && dz <= 10 && Math.floorMod(x, 2) == 0) set(x, FLOOR - 2, z, "spruce_planks");
                    set(x, FLOOR - 1, z, dz == 8 || dz == 10 ? "rail[shape=east_west]" : "air");
                    if (!inStation) for (int y = FLOOR; y <= FLOOR + 5; y++) set(x, y, z, "air");
                    else for (int y = FLOOR; y < top(side * dz); y++) set(x, y, z, "air");
                }
                if (!inStation) {
                    for (int y = FLOOR - 3; y <= FLOOR + 6; y++) { set(x, y, OZ + side * 6, "deepslate_tiles"); set(x, y, OZ + side * 12, "deepslate_tiles"); }
                    for (int dz = 6; dz <= 12; dz++) { set(x, FLOOR + 6, OZ + side * dz, "deepslate_tiles"); set(x, FLOOR - 3, OZ + side * dz, "deepslate_tiles"); }
                    if (Math.floorMod(x, 12) == 0) set(x, FLOOR + 4, OZ + side * 11, "redstone_lamp[lit=true]");
                }
            }
        }
    }

    /** Dark floor, white tactile dashes, yellow edge, light curb. */
    void platform() {
        for (int x = X0; x <= X1; x++) for (int dz = -6; dz <= 6; dz++) {
            int a = Math.abs(dz);
            String f = a == 6 ? "light_gray_concrete" : a == 5 ? "yellow_concrete" : a == 4 && Math.floorMod(x, 2) == 0 ? "white_concrete" : "gray_concrete";
            set(x, FLOOR, OZ + dz, f);
            for (int y = FLOOR - 3; y < FLOOR; y++) set(x, y, OZ + dz, "black_concrete");
        }
    }

    /** Red columns on the center line flaring into the vault, white benches and info screens. */
    void columns() {
        for (int cx : new int[]{-24, -8, 8, 24}) {
            int cz = OZ - 2;
            for (int y = FLOOR + 1; y <= top(-2); y++) for (int dz = -1; dz <= 1; dz++) for (int dx = 0; dx <= 1; dx++) set(cx + dx, y, cz + dz, "red_concrete");
            for (int dx = 0; dx <= 1; dx++) for (int side = -1; side <= 1; side += 2) {
                for (int k = 2; k <= 4; k++) for (int y = FLOOR + 4 + k; y <= top(-2 + side * k); y++) set(cx + dx, y, cz + side * k, "red_concrete");   // flare
                set(cx + dx, FLOOR + 2, cz + side, "white_concrete");                       // white inset with a screen
                set(cx + dx, FLOOR + 3, cz + side, "black_stained_glass");
            }
            for (int side = -1; side <= 1; side += 2) {
                int bx = side < 0 ? cx - 3 : cx + 3;
                set(bx, FLOOR + 1, cz, "smooth_quartz_stairs[facing=" + (side < 0 ? "west" : "east") + "]");
                set(bx + side, FLOOR + 1, cz, "smooth_quartz_stairs[facing=" + (side < 0 ? "west" : "east") + "]");
                set(side < 0 ? cx - 1 : cx + 2, FLOOR + 1, cz, "polished_diorite_wall");
            }
        }
    }

    /** A glass booth per route: colored posts, glass back, the portal surface is drawn by the client. */
    void booth(int i) {
        int cx = PORTALS[i][0], cz = PORTALS[i][1];
        String c = LINE[i];
        for (int dx = -3; dx <= 3; dx++) for (int dz = -1; dz <= 1; dz++) {
            set(cx + dx, FLOOR, cz + dz, c);
            for (int y = FLOOR + 1; y <= FLOOR + PH; y++) {
                boolean post = Math.abs(dx) == 3 && Math.abs(dz) == 1;
                boolean side = Math.abs(dx) == 3 || dz == -1;
                set(cx + dx, y, cz + dz, post ? c : side ? "glass_pane" : "air");
            }
            set(cx + dx, FLOOR + PH + 1, cz + dz, Math.abs(dx) == 3 || Math.abs(dz) == 1 ? c : "sea_lantern");
        }
        for (int dx = -3; dx <= 3; dx++) set(cx + dx, FLOOR + PH + 2, cz, "black_concrete");   // header board for the neon name
    }

    /** From the arrival point the three lines split: left, straight, right. */
    void lines() {
        for (int i = 0; i < 3; i++) {
            int gx = PORTALS[i][0];
            for (int z = OZ + 4; z >= OZ + 1 - i; z--) set(i - 1, FLOOR, z, LINE[i]);
            for (int x = Math.min(i - 1, gx); x <= Math.max(i - 1, gx); x++) set(x, FLOOR, OZ + 1 - i, LINE[i]);
            for (int z = OZ + 1 - i; z >= OZ - 1; z--) set(gx, FLOOR, z, LINE[i]);
        }
    }

    /** End walls with the tunnel mouths. */
    void ends() {
        for (int side = -1; side <= 1; side += 2) {
            int x = side < 0 ? X0 - 1 : X1 + 1;
            for (int dz = -WALL; dz <= WALL; dz++) for (int y = FLOOR - 3; y <= top(dz); y++) {
                boolean mouth = Math.abs(dz) >= 7 && Math.abs(dz) <= 11 && y >= FLOOR - 1 && y <= FLOOR + 5;
                set(x, y, OZ + dz, mouth ? "air" : Math.abs(dz) <= 6 && y > FLOOR && y <= FLOOR + 7 ? "white_concrete" : "black_concrete");
            }
        }
    }

    /** Dumps the plan as "x y z state" lines, for the preview renderer. */
    public static void main(String[] a) {
        StringBuilder b = new StringBuilder();
        java.util.Map<Long, String> last = new java.util.LinkedHashMap<>();
        build((x, y, z, st) -> last.put(((long) (x + 1000) << 40) | ((long) (y + 100) << 20) | (z - OZ + 1000), x + " " + y + " " + z + " " + st));
        for (String v : last.values()) b.append(v).append('\n');
        System.out.print(b);
    }
}
