package com.rodsquare.network;

/**
 * The lobby station as pure data: no Minecraft classes, so the exact same plan can be built on the server
 * and rendered offline by the preview tool (tools/preview). Blocks are vanilla block-state strings.
 */
public final class StationPlan {
    public interface Sink { void set(int x, int y, int z, String state); }

    public static final int OZ = 4000, FLOOR = 64, PW = 2, PH = 5, TRACK_Z = OZ + 10, X0 = -24, X1 = 24;
    public static final int[][] PORTALS = {{-12, OZ - 24}, {0, OZ - 24}, {12, OZ - 24}};
    public static final String[] LINE = {"lime_concrete", "red_concrete", "yellow_concrete"};

    final Sink s;
    StationPlan(Sink s) { this.s = s; }

    public static void build(Sink sink) {
        StationPlan p = new StationPlan(sink);
        p.shell(); p.tunnel(); p.platform(); p.hall();
        for (int i = 0; i < 3; i++) p.corridor(i);
        p.lines(); p.details();
    }

    void set(int x, int y, int z, String st) { s.set(x, y, z, st.contains(":") ? st : "minecraft:" + st); }
    void fill(int x0, int y0, int z0, int x1, int y1, int z1, String st) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, st);
    }

    /** Solid box with the station carved out of it. */
    void shell() {
        fill(X0 - 1, FLOOR - 4, OZ - 28, X1 + 1, FLOOR + 10, OZ + 16, "polished_deepslate");
        fill(X0, FLOOR + 1, OZ - 14, X1, FLOOR + 8, OZ + 7, "air");
        for (int x = X0; x <= X1; x++) for (int z = OZ - 14; z <= OZ + 7; z++) set(x, FLOOR, z, Math.floorMod(x + z, 2) == 0 ? "smooth_stone" : "polished_andesite");
        for (int y = FLOOR + 1; y <= FLOOR + 8; y++) {
            String w = y <= FLOOR + 1 ? "polished_deepslate" : y == FLOOR + 4 ? "black_concrete" : "white_concrete";
            for (int z = OZ - 14; z <= OZ + 7; z++) { set(X0 - 1, y, z, w); set(X1 + 1, y, z, w); }
            for (int x = X0; x <= X1; x++) set(x, y, OZ - 15, w);
        }
        fill(X0, FLOOR + 9, OZ - 14, X1, FLOOR + 9, OZ + 7, "smooth_quartz");
        for (int x = X0 + 2; x <= X1 - 2; x++) for (int z = OZ - 12; z <= OZ + 6; z += 6) if (Math.floorMod(x, 4) != 0) set(x, FLOOR + 9, z, "sea_lantern");
        for (int x = X0 + 2; x <= X1; x += 5) for (int z = OZ - 13; z <= OZ + 6; z += 5) set(x, FLOOR + 6, z, "light");
    }

    /** Track trench and the long dark tunnel the train comes out of. */
    void tunnel() {
        for (int x = -140; x <= 190; x++) {
            for (int z = OZ + 7; z <= OZ + 15; z++) for (int y = FLOOR - 3; y <= FLOOR + 6; y++) {
                boolean in = z >= OZ + 8 && z <= OZ + 14 && y >= FLOOR - 1 && y <= FLOOR + 5;
                if (x >= X0 && x <= X1 && z == OZ + 7) continue;
                set(x, y, z, in ? "air" : x >= X0 && x <= X1 ? "white_concrete" : "deepslate_tiles");
            }
            for (int z = OZ + 8; z <= OZ + 14; z++) set(x, FLOOR - 2, z, "gravel");
            for (int z = OZ + 9; z <= OZ + 12; z++) if (Math.floorMod(x, 2) == 0) set(x, FLOOR - 2, z, "spruce_planks");
            set(x, FLOOR - 1, OZ + 9, "rail[shape=east_west]");
            set(x, FLOOR - 1, OZ + 12, "rail[shape=east_west]");
            if (Math.abs(x) > X1 + 2 && Math.floorMod(x, 12) == 0) set(x, FLOOR + 4, OZ + 14, "redstone_lamp[lit=true]");
        }
        for (int x = X0; x <= X1; x += 4) set(x, FLOOR + 5, OZ + 13, "light");
        for (int x : new int[]{X0 + 1, X1 - 1}) { set(x, FLOOR + 4, OZ + 14, "redstone_lamp[lit=true]"); set(x, FLOOR + 3, OZ + 14, "polished_blackstone_wall"); }
    }

    void platform() {
        fill(X0, FLOOR, OZ + 7, X1, FLOOR, OZ + 7, "yellow_concrete");
        fill(X0, FLOOR - 1, OZ + 7, X1, FLOOR - 1, OZ + 7, "polished_deepslate");
        for (int x = X0 + 4; x <= X1 - 4; x += 8) {
            fill(x, FLOOR + 1, OZ + 1, x, FLOOR + 8, OZ + 1, "polished_deepslate");
            set(x, FLOOR + 6, OZ + 2, "lantern");
            set(x, FLOOR + 5, OZ + 2, "polished_blackstone_wall");
            if (Math.abs(x) >= 12) {   // keep the middle of the platform open: it's the way to the hall
                for (int d = 1; d <= 2; d++) { set(x - d, FLOOR + 1, OZ + 1, "spruce_stairs[facing=north]"); set(x + d, FLOOR + 1, OZ + 1, "spruce_stairs[facing=north]"); }
                set(x + 3, FLOOR + 1, OZ + 1, "cauldron");
                set(x - 3, FLOOR + 1, OZ + 1, "potted_fern");
            }
        }
    }

    void hall() {
        for (int x = X0; x <= X1; x++) if (Math.abs(x) > 8) {
            fill(x, FLOOR + 1, OZ - 1, x, FLOOR + 3, OZ - 1, "white_concrete");
            set(x, FLOOR + 4, OZ - 1, "smooth_quartz_slab");
        }
        for (int i = 0; i < 3; i++) for (int x = 10; x <= 22; x++) {
            String c = Math.floorMod(x, 4) == 0 ? "white_concrete" : LINE[i];
            set(x, FLOOR + 1 + i, OZ, c); set(-x, FLOOR + 1 + i, OZ, c);
        }
        for (int z : new int[]{OZ - 10, OZ - 6}) {
            set(X0, FLOOR + 1, z, "iron_block"); set(X0, FLOOR + 2, z, "orange_stained_glass"); set(X0, FLOOR + 3, z, "ochre_froglight");
            set(X0, FLOOR + 1, z + 1, "iron_block"); set(X0, FLOOR + 2, z + 1, "light_blue_stained_glass"); set(X0, FLOOR + 3, z + 1, "sea_lantern");
        }
        fill(X1 - 2, FLOOR + 1, OZ - 11, X1, FLOOR + 1, OZ - 5, "dark_oak_planks");
        fill(X1 - 2, FLOOR + 2, OZ - 11, X1 - 2, FLOOR + 3, OZ - 5, "glass_pane");
        fill(X1 - 2, FLOOR + 4, OZ - 11, X1, FLOOR + 4, OZ - 5, "dark_oak_slab");
        set(X1 - 1, FLOOR + 3, OZ - 8, "lantern");
        for (int[] p : new int[][]{{-18, OZ - 3}, {18, OZ - 3}, {-6, OZ - 13}, {6, OZ - 13}}) { set(p[0], FLOOR + 1, p[1], "flowering_azalea"); set(p[0], FLOOR + 2, p[1], "azalea_leaves[persistent=true]"); }
    }

    void corridor(int i) {
        int cx = PORTALS[i][0];
        fill(cx - 3, FLOOR + 1, OZ - 27, cx + 3, FLOOR + 6, OZ - 15, "air");
        fill(cx - 3, FLOOR, OZ - 27, cx + 3, FLOOR, OZ - 15, "polished_andesite");
        fill(cx - 3, FLOOR + 7, OZ - 27, cx + 3, FLOOR + 7, OZ - 15, "smooth_quartz");
        for (int z = OZ - 27; z <= OZ - 15; z++) for (int y = FLOOR + 1; y <= FLOOR + 6; y++) {
            String w = y == FLOOR + 4 ? LINE[i] : y <= FLOOR + 1 ? "polished_deepslate" : "white_concrete";
            set(cx - 4, y, z, w); set(cx + 4, y, z, w);
        }
        for (int z = OZ - 26; z <= OZ - 16; z += 3) set(cx, FLOOR + 7, z, "sea_lantern");
        for (int z = OZ - 26; z <= OZ - 16; z += 4) set(cx, FLOOR + 4, z, "light");
        for (int dx = -PW - 1; dx <= PW + 1; dx++) for (int y = FLOOR + 1; y <= FLOOR + PH + 1; y++) {
            boolean frame = Math.abs(dx) == PW + 1 || y == FLOOR + PH + 1;
            set(cx + dx, y, OZ - 24, frame ? "polished_deepslate" : "air");
        }
        set(cx - PW - 1, FLOOR + PH + 2, OZ - 24, LINE[i]); set(cx + PW + 1, FLOOR + PH + 2, OZ - 24, LINE[i]);
        fill(cx - 3, FLOOR + 1, OZ - 15, cx + 3, FLOOR + 6, OZ - 15, "air");
    }

    void lines() {
        int[] start = {-2, 0, 2};
        for (int i = 0; i < 3; i++) {
            int sx = start[i], gx = PORTALS[i][0];
            for (int z = OZ + 3; z >= OZ - 6; z--) set(sx, FLOOR, z, LINE[i]);
            for (int z = OZ - 6; z >= OZ - 6 - i; z--) set(sx, FLOOR, z, LINE[i]);
            for (int x = Math.min(sx, gx); x <= Math.max(sx, gx); x++) set(x, FLOOR, OZ - 6 - i, LINE[i]);
            for (int z = OZ - 6 - i; z >= OZ - 23; z--) for (int w = -1; w <= 1; w++) if (z < OZ - 14 || w == 0) set(gx + w, FLOOR, z, LINE[i]);
        }
    }

    void details() {
        for (int x : new int[]{-21, -6, 6, 21}) {
            fill(x - 1, FLOOR + 5, OZ - 15, x + 1, FLOOR + 7, OZ - 15, "black_concrete");
            set(x, FLOOR + 6, OZ - 15, x < 0 ? "purple_concrete" : "cyan_concrete");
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
