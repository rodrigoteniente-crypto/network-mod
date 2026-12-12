package com.rodsquare.network;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Images and GIFs shared through the server (clan map layer, city screens). Content-addressed by SHA-1,
 * stored under world/network-media, streamed in 30 KB slices, with size and per-player quotas.
 */
public final class Media {
    static final int CHUNK = 30000, MAX = 2_500_000, QUOTA = 24_000_000;
    static final Map<UUID, Map<String, ByteArrayOutputStream>> UPLOADS = new HashMap<>();
    static final Map<UUID, Integer> USED = new HashMap<>();

    static Path dir(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("network-media"); }
    static boolean valid(String key) { return key.matches("[0-9a-f]{40}"); }
    static boolean exists(MinecraftServer s, String key) { return valid(key) && Files.exists(dir(s).resolve(key)); }

    static String sha1(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(b)); } catch (Exception e) { return ""; }
    }

    /** A slice from a client: an upload (part >= 0) or a request for a file it lacks (part == -1). */
    static void blob(ServerPlayer p, NetworkMod.Blob b) {
        if (b.key().startsWith("r:")) { Radio.blob(p, b); return; }
        if (b.key().startsWith("ru:")) { RadioAdmin.blob(p, b); return; }   // the owner's radio maker: songs and logos, up   // the radio's files travel the same way
        MinecraftServer s = p.server;
        if (!valid(b.key())) return;
        if (b.part() == -1) { sendTo(p, b.key()); return; }   // (budgeted inside)
        boolean allowed = p.hasPermissions(2) || Social.get(s).memberOf.containsKey(p.getUUID()) || Rooms.canUpload(p) || Stickers.get(s).makers.contains(p.getUUID());   // clan maps, admin screens, room pictures, the workshop's designs
        if (!allowed) return;
        int used = USED.merge(p.getUUID(), b.data().length, Integer::sum);
        if (used > QUOTA && !p.hasPermissions(2) || b.total() * (long) CHUNK > MAX + CHUNK) { UPLOADS.remove(p.getUUID()); return; }   // admins fill the image bank: no quota for them
        var mine = UPLOADS.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        var out = mine.computeIfAbsent(b.key(), k -> new ByteArrayOutputStream());
        out.writeBytes(b.data());
        if (b.part() + 1 < b.total()) return;
        mine.remove(b.key());
        byte[] all = out.toByteArray();
        if (all.length > MAX || !sha1(all).equals(b.key())) { Fx.err(p, "IMAGEN", "La imagen no llegó bien. Probá de nuevo."); return; }
        try {
            Files.createDirectories(dir(s));
            Files.write(dir(s).resolve(b.key()), all);
            Net.send(p, "uploaded", Map.of("key", b.key()));
        } catch (Exception e) { NetworkMod.LOG.warn("media write failed: {}", e.toString()); }
    }

    /**
     * What each player may download: 60 files and 48 MB a minute, and the same file not again within 20 s.
     * Every image is cached on the client after the first time, so a game never comes near; a flood is someone pulling on purpose.
     */
    static final Map<UUID, long[]> DOWN = new HashMap<>();   // {minute window start (ticks), files, bytes, alerted}
    static final Map<UUID, Map<String, Integer>> RECENT = new HashMap<>();
    static final int FILES_MIN = 60;
    static final long BYTES_MIN = 48_000_000L;
    static boolean budget(ServerPlayer p, String key, long size) {
        int now = p.server.getTickCount();
        Map<String, Integer> rec = RECENT.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Integer last = rec.get(key);
        if (last != null && now - last < 400) return false;   // the same one again at once: already on its way
        long[] d = DOWN.computeIfAbsent(p.getUUID(), k -> new long[]{now, 0, 0, 0});
        if (now - d[0] >= 1200) { d[0] = now; d[1] = 0; d[2] = 0; d[3] = 0; rec.values().removeIf(t -> now - t >= 400); }
        if (d[1] + 1 > FILES_MIN || d[2] + size > BYTES_MIN) {
            if (d[3] == 0) { d[3] = 1; Audit.alert(p, 2, "descargas", "pidió más de " + FILES_MIN + " archivos o " + BYTES_MIN / 1_000_000 + " MB en un minuto: se frenan hasta el minuto siguiente"); }
            return false;
        }
        d[1]++; d[2] += size;
        rec.put(key, now);
        return true;
    }

    static void sendTo(ServerPlayer p, String key) {
        try {
            if (!exists(p.server, key)) return;
            if (!budget(p, key, Files.size(dir(p.server).resolve(key)))) return;
            byte[] all = Files.readAllBytes(dir(p.server).resolve(key));
            int total = Math.max(1, (all.length + CHUNK - 1) / CHUNK);
            for (int i = 0; i < total; i++) {
                int from = i * CHUNK, to = Math.min(all.length, from + CHUNK);
                byte[] part = java.util.Arrays.copyOfRange(all, from, to);
                PacketDistributor.sendToPlayer(p, new NetworkMod.Blob(key, i, total, part));
            }
        } catch (Exception e) { NetworkMod.LOG.warn("media read failed: {}", e.toString()); }
    }
}
