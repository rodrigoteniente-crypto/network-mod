package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * The screens down the four corridors out of the square: which live each shows now and its picture. The lives go round
 * them, a different one on each, the next every 15 seconds (on the wall clock, so all players see the same). With none
 * on, or its picture not here yet, the screen does what it always did.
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

    /** The live screen i shows now (the lives by turns), or null. */
    static JsonObject liveFor(int i) {
        if (!CityPlan.HALL.contains(i)) return null;
        List<JsonObject> l = lives();
        if (l.isEmpty()) return null;
        int k = 0;
        for (int h : CityPlan.HALL) { if (h == i) break; k++; }
        long slot = System.currentTimeMillis() / 15000L;
        return l.get((int) Math.floorMod(k + slot, (long) l.size()));
    }

    /** Its picture, when one is here: the small copy (or the whole one when you have it). */
    static TvClient.Scr tex(int i) {
        JsonObject o = liveFor(i);
        return o == null ? null : TvClient.hall(pos(o));
    }

    /** The screens that can show a live. */
    static List<Integer> screens() { return new ArrayList<>(CityPlan.HALL); }
}
