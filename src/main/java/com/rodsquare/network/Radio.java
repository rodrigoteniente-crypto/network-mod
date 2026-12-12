package com.rodsquare.network;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Header;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The radio, server side: every folder in the world's network-radio is a station and its MP3s are the playlist. Nobody
 * "plays" it: the position is worked out from the clock (the playlist loops from the epoch), so everyone hears the same
 * second. The files go to the players in slices, as the images do.
 */
final class Radio {
    private Radio() { }

    record Track(Path file, String name, long ms) { }
    /** id: its folder; name: what it is called (name.txt in the folder, else the folder's name), so a new name breaks no radio set to it. */
    record Station(String id, String name, List<Track> tracks, Path logo) { }

    static final Map<String, Station> ST = new LinkedHashMap<>();
    static final Map<String, Long> MS = new HashMap<>();   // duration by "path|size|mtime": the files are read once
    static long scannedAt;

    static Path dir(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("network-radio"); }

    /** How long an MP3 plays, from its frame headers. */
    static long duration(Path f) {
        try {
            String key = f + "|" + Files.size(f) + "|" + Files.getLastModifiedTime(f).toMillis();
            Long known = MS.get(key);
            if (known != null) return known;
            float ms = 0;
            try (InputStream in = new BufferedInputStream(Files.newInputStream(f))) {
                Bitstream bs = new Bitstream(in);
                Header h;
                while ((h = bs.readFrame()) != null) { ms += h.ms_per_frame(); bs.closeFrame(); }
                bs.close();
            }
            MS.put(key, (long) ms);
            return (long) ms;
        } catch (Exception e) { NetworkMod.LOG.warn("radio: cannot read {}: {}", f, e.toString()); return 0; }
    }

    static synchronized void scan(MinecraftServer s) {
        ST.clear();
        scannedAt = System.currentTimeMillis();
        try {
            Files.createDirectories(dir(s));
            List<Path> dirs = new ArrayList<>();
            try (var ds = Files.newDirectoryStream(dir(s), Files::isDirectory)) { ds.forEach(dirs::add); }
            dirs.sort(null);
            for (Path d : dirs) {
                List<Path> mp3 = new ArrayList<>();
                Path logo = null;
                try (var fs = Files.newDirectoryStream(d)) {
                    for (Path f : fs) {
                        String n = f.getFileName().toString().toLowerCase();
                        if (n.endsWith(".mp3") || !n.contains(".")) mp3.add(f);   // (a file uploaded without its ending is tried as an MP3 too)
                        else if (logo == null && n.startsWith("logo.") && (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")) && Files.size(f) < 400_000) logo = f;
                    }
                }
                mp3.sort(null);
                String sid = d.getFileName().toString(), name = sid;
                try {   // (0.73, the radio maker's) order.txt: the songs' order, a file a line; name.txt: the station's name
                    Path of = d.resolve("order.txt"), nf = d.resolve("name.txt");
                    if (Files.exists(of)) { List<String> ord = Files.readAllLines(of); mp3.sort(java.util.Comparator.comparingInt(f -> { int i = ord.indexOf(f.getFileName().toString()); return i < 0 ? Integer.MAX_VALUE : i; })); }   // (stable: the ones not in it stay last, by name)
                    if (Files.exists(nf)) { String n = Files.readString(nf).strip(); if (!n.isEmpty()) name = n.length() > 40 ? n.substring(0, 40) : n; }
                } catch (Exception e) { NetworkMod.LOG.warn("radio: {}: {}", d, e.toString()); }
                List<Track> tr = new ArrayList<>();
                for (Path f : mp3) {
                    long ms = duration(f);
                    String n = f.getFileName().toString();
                    if (ms > 1000) tr.add(new Track(f, n.toLowerCase().endsWith(".mp3") ? n.substring(0, n.length() - 4) : n, ms));
                    else NetworkMod.LOG.warn("radio: {} is not an MP3 it can play", f);
                }
                if (!tr.isEmpty()) ST.put(sid, new Station(sid, name, tr, logo));
            }
        } catch (Exception e) { NetworkMod.LOG.warn("radio scan failed: {}", e.toString()); }
    }

    static void send(ServerPlayer p) {
        if (System.currentTimeMillis() - scannedAt > 60_000) scan(p.server);
        List<Object> list = new ArrayList<>();
        for (Station st : ST.values()) {
            List<Object> tr = new ArrayList<>();
            for (Track t : st.tracks()) tr.add(Map.of("n", t.name(), "ms", t.ms(), "f", t.file().getFileName().toString()));
            long lv = 0;
            try { if (st.logo() != null) lv = Files.getLastModifiedTime(st.logo()).toMillis(); } catch (Exception ignored) { }
            long bytes = 0;   // (0.74.2) what it weighs on the server's disk: its songs and its picture
            try { for (Track t : st.tracks()) bytes += Files.size(t.file()); if (st.logo() != null) bytes += Files.size(st.logo()); } catch (Exception ignored) { }
            list.add(Map.of("id", st.id(), "name", st.name(), "logo", st.logo() != null, "lv", lv, "tracks", tr, "bytes", bytes));
        }
        Net.send(p, "radio", Map.of("now", System.currentTimeMillis(), "st", list));
    }

    /** A request from a client for one file: "r:station|0" is its first track, "r:station|logo" its picture. */
    static void blob(ServerPlayer p, NetworkMod.Blob b) {
        if (b.part() != -1 || b.key().length() > 300) return;
        String k = b.key().substring(2);
        int bar = k.lastIndexOf('|');
        if (bar < 0) return;
        Station st = ST.get(k.substring(0, bar));
        if (st == null) return;
        String what = k.substring(bar + 1);
        try {
            Path f;
            if (what.equals("logo")) f = st.logo();
            else { int i = Integer.parseInt(what); f = i >= 0 && i < st.tracks().size() ? st.tracks().get(i).file() : null; }
            if (f == null) return;
            var mine = QUEUE.computeIfAbsent(p.getUUID(), u -> new java.util.ArrayDeque<>());
            for (Object[] q : mine) if (q[0].equals(b.key())) return;   // already on its way
            if (!Media.budget(p, b.key(), Files.size(f))) return;   // the same budget as images
            mine.add(new Object[]{b.key(), bytes(f), new int[]{0}});
        } catch (Exception e) { NetworkMod.LOG.warn("radio send failed: {}", e.toString()); }
    }

    /**
     * Files on their way to each player: {key, bytes, next slice}. A song is megabytes: sent whole in one tick to everyone
     * near a radio that was just turned on, it flooded their connections (and held the server's thread reading it once each),
     * and they timed out (0.68). Now two slices a tick each, forty-eight a tick in all, and each file read once.
     */
    static final Map<java.util.UUID, java.util.ArrayDeque<Object[]>> QUEUE = new HashMap<>();
    static final Map<String, java.lang.ref.SoftReference<byte[]>> BYTES = new HashMap<>();
    static final int EACH = 2, ALL = 48;

    static byte[] bytes(Path f) throws java.io.IOException {
        String k = f + "|" + Files.size(f) + "|" + Files.getLastModifiedTime(f).toMillis();
        var r = BYTES.get(k);
        byte[] b = r == null ? null : r.get();
        if (b == null) { b = Files.readAllBytes(f); BYTES.put(k, new java.lang.ref.SoftReference<>(b)); }
        return b;
    }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (QUEUE.isEmpty()) return;
        int left = ALL;
        for (var it = QUEUE.entrySet().iterator(); it.hasNext() && left > 0; ) {
            var en = it.next();
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(en.getKey());
            if (p == null || en.getValue().isEmpty()) { it.remove(); continue; }
            for (int n = 0; n < EACH && left > 0 && !en.getValue().isEmpty(); n++, left--) {
                Object[] q = en.getValue().peek();
                byte[] all = (byte[]) q[1];
                int[] at = (int[]) q[2];
                int total = Math.max(1, (all.length + Media.CHUNK - 1) / Media.CHUNK), from = at[0] * Media.CHUNK, to = Math.min(all.length, from + Media.CHUNK);
                PacketDistributor.sendToPlayer(p, new NetworkMod.Blob((String) q[0], at[0], total, java.util.Arrays.copyOfRange(all, from, to)));
                if (++at[0] >= total) en.getValue().poll();
            }
        }
    }

    /** Whose radio is on, and which station: everybody is told, so the ones near hear it (only in EL POZO; that is decided on their side). */
    static final Map<java.util.UUID, String> ON = new HashMap<>();

    static void on(ServerPlayer p, String st) {
        st = st == null || st.length() > 80 || !ST.containsKey(st) ? "" : st;
        if (st.equals(ON.getOrDefault(p.getUUID(), ""))) return;
        if (st.isEmpty()) ON.remove(p.getUUID()); else ON.put(p.getUUID(), st);
        for (ServerPlayer t : p.server.getPlayerList().getPlayers()) Net.send(t, "radioNear", Map.of("u", p.getUUID().toString(), "s", st));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        send(p);
        ON.forEach((u, st) -> Net.send(p, "radioNear", Map.of("u", u.toString(), "s", st)));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer gone) QUEUE.remove(gone.getUUID());
        if (e.getEntity() instanceof ServerPlayer p && ON.remove(p.getUUID()) != null)
            for (ServerPlayer t : p.server.getPlayerList().getPlayers()) Net.send(t, "radioNear", Map.of("u", p.getUUID().toString(), "s", ""));
    }
}
