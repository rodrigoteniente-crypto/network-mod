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
    record Station(String id, List<Track> tracks, Path logo) { }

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
                List<Track> tr = new ArrayList<>();
                for (Path f : mp3) {
                    long ms = duration(f);
                    String n = f.getFileName().toString();
                    if (ms > 1000) tr.add(new Track(f, n.toLowerCase().endsWith(".mp3") ? n.substring(0, n.length() - 4) : n, ms));
                    else NetworkMod.LOG.warn("radio: {} is not an MP3 it can play", f);
                }
                if (!tr.isEmpty()) ST.put(d.getFileName().toString(), new Station(d.getFileName().toString(), tr, logo));
            }
        } catch (Exception e) { NetworkMod.LOG.warn("radio scan failed: {}", e.toString()); }
    }

    static void send(ServerPlayer p) {
        if (System.currentTimeMillis() - scannedAt > 60_000) scan(p.server);
        List<Object> list = new ArrayList<>();
        for (Station st : ST.values()) {
            List<Object> tr = new ArrayList<>();
            for (Track t : st.tracks()) tr.add(Map.of("n", t.name(), "ms", t.ms()));
            list.add(Map.of("id", st.id(), "logo", st.logo() != null, "tracks", tr));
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
            if (!Media.budget(p, b.key(), Files.size(f))) return;   // the same budget as images
            byte[] all = Files.readAllBytes(f);
            int total = Math.max(1, (all.length + Media.CHUNK - 1) / Media.CHUNK);
            for (int i = 0; i < total; i++) {
                int from = i * Media.CHUNK, to = Math.min(all.length, from + Media.CHUNK);
                PacketDistributor.sendToPlayer(p, new NetworkMod.Blob(b.key(), i, total, java.util.Arrays.copyOfRange(all, from, to)));
            }
        } catch (Exception e) { NetworkMod.LOG.warn("radio send failed: {}", e.toString()); }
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
        if (e.getEntity() instanceof ServerPlayer p && ON.remove(p.getUUID()) != null)
            for (ServerPlayer t : p.server.getPlayerList().getPlayers()) Net.send(t, "radioNear", Map.of("u", p.getUUID().toString(), "s", ""));
    }
}
