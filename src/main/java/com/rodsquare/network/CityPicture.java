package com.rodsquare.network;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The city's map, whole, for everyone (0.72): the server looks at every chunk of the city once in a while, a few a tick,
 * and sends the colours to whoever is in it. Nobody discovers the city by walking it any more (the gathering world's map,
 * with its terminals, still is).
 */
@EventBusSubscriber(modid = "network")
public final class CityPicture {
    private CityPicture() { }

    /** chunk key -> 256 colours (ABGR, as the client's map keeps them; 0 nothing there). */
    static final Map<Long, int[]> COLS = new HashMap<>();
    static List<Long> todo = new ArrayList<>();
    static int version;
    static byte[] packed;
    static long doneAt;
    static final Map<UUID, Integer> SENT = new HashMap<>();
    static final int PART = 28000, EVERY = 20 * 60 * 30;

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        ServerLevel l = s.getLevel(Plots.WORLD);
        if (l == null) return;
        if (todo.isEmpty() && (packed == null || s.getTickCount() - doneAt > EVERY) && s.getTickCount() > 200) {   // look again
            int half = (Plots.R + 1) * Plots.CELL;
            int x0 = (Plots.OX - half) >> 4, x1 = (Plots.OX + half) >> 4, z0 = (Plots.OZ - half) >> 4, z1 = (Plots.OZ + half) >> 4;
            for (int cz = z0; cz <= z1; cz++) for (int cx = x0; cx <= x1; cx++) todo.add((long) cx << 32 | (cz & 0xFFFFFFFFL));
            doneAt = s.getTickCount();
        }
        for (int n = 0; n < 4 && !todo.isEmpty(); n++) {
            long k = todo.remove(todo.size() - 1);
            int cx = (int) (k >> 32), cz = (int) k;
            sample(l, cx, cz, k);
            if (todo.isEmpty()) pack(s);
        }
    }

    static void sample(ServerLevel l, int cx, int cz, long k) {
        var ch = l.getChunk(cx, cz);
        int[] c = new int[256];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int y = ch.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            int yn = z > 0 ? ch.getHeight(Heightmap.Types.WORLD_SURFACE, x, z - 1) : y, yw = x > 0 ? ch.getHeight(Heightmap.Types.WORLD_SURFACE, x - 1, z) : y;
            p.set((cx << 4) + x, y, (cz << 4) + z);
            var st = ch.getBlockState(p);
            MapColor mc = st.getMapColor(l, p);
            if (mc == MapColor.NONE) continue;
            int slope = (y - yn) + (y - yw);
            c[z * 16 + x] = mc.calculateRGBColor(slope < -2 ? MapColor.Brightness.LOWEST : slope > 0 ? MapColor.Brightness.HIGH : slope < 0 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL);
            any = true;
        }
        if (any) COLS.put(k, c); else COLS.remove(k);
    }

    static void pack(MinecraftServer s) {
        try {
            var bo = new java.io.ByteArrayOutputStream();
            try (var out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(bo))) {
                out.writeInt(COLS.size());
                for (var en : COLS.entrySet()) { out.writeLong(en.getKey()); for (int v : en.getValue()) out.writeInt(v); }
            }
            packed = bo.toByteArray();
            version++;
            NetworkMod.LOG.info("[mapa] ciudad entera: {} chunks, {} KB", COLS.size(), packed.length / 1024);
            for (ServerPlayer p : s.getPlayerList().getPlayers()) offer(p);
        } catch (Exception ex) { NetworkMod.LOG.warn("[mapa] {}", ex.toString()); }
    }

    /** To someone in the city who does not have this version yet. */
    static void offer(ServerPlayer p) {
        if (packed == null || p.level().dimension() != Plots.WORLD || SENT.getOrDefault(p.getUUID(), -1) == version) return;
        SENT.put(p.getUUID(), version);
        String all = Base64.getEncoder().encodeToString(packed);
        int n = (all.length() + PART - 1) / PART;
        for (int i = 0; i < n; i++) Net.send(p, "cityPic", Map.of("v", version, "i", i, "n", n, "d", all.substring(i * PART, Math.min(all.length(), (i + 1) * PART))));
    }

    @SubscribeEvent
    public static void moved(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) { if (e.getEntity() instanceof ServerPlayer p) offer(p); }
    @SubscribeEvent
    public static void in(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) { SENT.remove(p.getUUID()); offer(p); } }
}
