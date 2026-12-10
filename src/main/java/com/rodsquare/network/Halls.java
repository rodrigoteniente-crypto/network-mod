package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * The screens down the four ways out of the square (0.69), and the cinema's: which live each shows now and its picture.
 * The lives go round the ways' screens, a different one on each, the next every 15 seconds (on the wall clock, so all
 * players see the same). With none on, or its picture not here yet, the screen does what it always did.
 */
final class Halls {
    static long listedAt;
    static List<JsonObject> lives = List.of();

    /** The lives on now, always in the same order. */
    static List<JsonObject> lives() {
        if (listedAt != System.identityHashCode(TvClient.live)) {
            List<JsonObject> l = new ArrayList<>(TvClient.live);
            l.sort(Comparator.comparing(o -> NetClient.s(o, "u", "")));
            lives = l;
            listedAt = System.identityHashCode(TvClient.live);
        }
        return lives;
    }

    static BlockPos pos(JsonObject o) { return new BlockPos(NetClient.i(o, "x", 0), NetClient.i(o, "y", 0), NetClient.i(o, "z", 0)); }

    /** The live screen i shows now, or null: the cinema the one the staff put on; the ways' screens, the lives by turns. */
    static JsonObject liveFor(int i) {
        if (i == CityPlan.CINE_SCREEN) { for (JsonObject o : TvClient.live) if (NetClient.b(o, "cine")) return o; return null; }
        if (!CityPlan.HALL.contains(i)) return null;
        List<JsonObject> l = lives();
        if (l.isEmpty()) return null;
        int k = 0;
        for (int h : CityPlan.HALL) { if (h == i) break; k++; }
        long slot = System.currentTimeMillis() / 15000L;
        return l.get((int) Math.floorMod(k + slot, (long) l.size()));
    }

    /** Its picture, when one is here: the cinema's whole; the ways', the small copy (or the whole one when you have it). */
    static TvClient.Scr tex(int i) {
        JsonObject o = liveFor(i);
        if (o == null) return null;
        BlockPos p = pos(o);
        if (i == CityPlan.CINE_SCREEN) { TvClient.Scr s = TvClient.screen(p); return s != null ? s : TvClient.hall(p); }
        return TvClient.hall(p);
    }

    /** The screens that can show a live. */
    static List<Integer> screens() {
        List<Integer> l = new ArrayList<>(CityPlan.HALL);
        if (CityPlan.CINE_SCREEN >= 0) l.add(CityPlan.CINE_SCREEN);
        return l;
    }

    /** What the cinema shows now: {name, title}, or null. */
    static String[] cinema() {
        for (JsonObject o : TvClient.live) if (NetClient.b(o, "cine")) return new String[]{NetClient.s(o, "n", "?"), NetClient.s(o, "t", "")};
        return null;
    }

    /** A counter at x, y, z: 1 the market's, 2 the plots', 0 none. */
    static int desk(int x, int y, int z) {
        int[] m = CityPlan.MARKET_DESK, p = CityPlan.PLOTS_DESK;
        if (x >= m[0] && x <= m[1] && y == m[2] && z >= m[3] && z <= m[4]) return 1;
        if (x >= p[0] && x <= p[1] && y == p[2] && z >= p[3] && z <= p[4]) return 2;
        return 0;
    }
}
