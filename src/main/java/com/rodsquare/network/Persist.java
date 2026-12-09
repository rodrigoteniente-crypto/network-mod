package com.rodsquare.network;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Money moved: what it touched is saved together at the end of that tick. The players involved (their inventories),
 * the mod's data (lots, flats, the clan's pool) and, only when diamonds were taken from chests, the city's chunks.
 * Saved apart, at different moments, a crash in between could keep both the lot and the diamonds; now a crash keeps
 * both or neither. (Every player and every chunk each time cost ~150 ms a purchase on the server: only what moved now.)
 */
final class Persist {
    static final Set<ServerPlayer> WHO = new HashSet<>();
    static boolean pending, chests;

    static void soon(ServerPlayer p) { pending = true; WHO.add(p); }

    static java.lang.reflect.Method SAVE;
    static void save(ServerPlayer p) {
        try {
            if (SAVE == null) { SAVE = net.minecraft.server.players.PlayerList.class.getDeclaredMethod("save", ServerPlayer.class); SAVE.setAccessible(true); }
            SAVE.invoke(p.server.getPlayerList(), p);
        } catch (Exception e) { p.server.getPlayerList().saveAll(); }   // (if the game's own one-player save cannot be reached: all of them)
    }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (!pending) return;
        pending = false;
        var s = e.getServer();
        long t0 = System.nanoTime();
        try {
            for (ServerPlayer p : WHO) if (!p.hasDisconnected()) save(p);
            s.overworld().getDataStorage().save();
            if (chests) { var city = s.getLevel(Plots.WORLD); if (city != null) city.getChunkSource().save(false); }
        } catch (Exception x) { NetworkMod.LOG.warn("persist failed: {}", x.toString()); }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (ms > 50) NetworkMod.LOG.info("[seguridad] guardado tras movimiento de diamantes: {} ms ({} jugadores{})", ms, WHO.size(), chests ? ", cofres" : "");
        WHO.clear(); chests = false;
    }
}
