package com.rodsquare.network;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Money moved: everything it touched is saved together at the end of that tick, the players (their inventories), the
 * mod's data (lots, flats, the clan's pool) and the chunks (the chests it was paid from). Saved apart, at different
 * moments, a crash in between could keep both the lot and the diamonds; now a crash keeps both or neither.
 */
final class Persist {
    static boolean pending;
    static MinecraftServer server;

    static void soon(MinecraftServer s) { pending = true; server = s; }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (!pending) return;
        pending = false;
        var s = e.getServer();
        long t0 = System.nanoTime();
        try {
            s.getPlayerList().saveAll();
            s.overworld().getDataStorage().save();
            var city = s.getLevel(Plots.WORLD);
            if (city != null) city.getChunkSource().save(false);   // (the chests: only chunks that changed are written)
        } catch (Exception x) { NetworkMod.LOG.warn("persist failed: {}", x.toString()); }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (ms > 50) NetworkMod.LOG.info("[seguridad] guardado tras movimiento de diamantes: {} ms", ms);
    }
}
