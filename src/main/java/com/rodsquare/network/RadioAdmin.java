package com.rodsquare.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The owner's radio maker (0.73), server side: stations made from the game instead of by hand in the server's files.
 * Operators only. A song or a logo comes up in slices ("ru:station|file.mp3", "ru:station|logo") into a file apart
 * and takes its place only once whole and checked; the rest are small messages (a new name, an order, something deleted).
 * Nothing here can leave the world's network-radio folder: names are cleaned first and a path is checked before it is used.
 */
final class RadioAdmin {
    private RadioAdmin() { }

    static final long MAX_SONG = 40_000_000L, MAX_LOGO = 399_000L;
    /** One file on its way up per operator: {key, the file apart, next slice}. */
    static final Map<UUID, Object[]> UP = new HashMap<>();

    /** A name with nothing a path could use: letters, digits, spaces, dot, dash, underscore; never starting with a dot. */
    static String clean(String s, int max) {
        s = s == null ? "" : s.replaceAll("[^\\p{L}\\p{N} ._-]", "").strip();
        while (s.startsWith(".")) s = s.substring(1).strip();
        return s.length() > max ? s.substring(0, max).strip() : s;
    }

    /** The station's folder, or null if that is not a name of ours. */
    static Path station(MinecraftServer s, String id) {
        if (id == null || id.isEmpty() || id.length() > 80) return null;
        Path root = Radio.dir(s).toAbsolutePath().normalize();
        Path there = in(root, id);   // one already there (made by hand, whatever its name): found by looking, never by building its path
        if (there != null) return Files.isDirectory(there) ? there : null;
        if (id.length() > 40 || !clean(id, 40).equals(id)) return null;
        Path d = root.resolve(id).normalize();
        return root.equals(d.getParent()) ? d : null;
    }
    /** What is called `name` in a folder, by looking through it; null if nothing is. */
    static Path in(Path dir, String name) {
        if (dir == null || !Files.isDirectory(dir)) return null;
        try (var fs = Files.newDirectoryStream(dir)) { for (Path f : fs) if (f.getFileName().toString().equals(name)) return f; } catch (Exception ignored) { }
        return null;
    }
    /** A song's file in it, or null. */
    static Path song(Path dir, String f) {
        if (dir == null || f == null || f.isEmpty() || f.length() > 84 || !clean(f, 84).equals(f)) return null;
        Path p = dir.resolve(f).normalize();
        return dir.equals(p.getParent()) ? p : null;
    }

    static void fail(ServerPlayer p, String key, String why) {
        Object[] u = UP.remove(p.getUUID());
        if (u != null) try { Files.deleteIfExists((Path) u[1]); } catch (Exception ignored) { }
        Net.send(p, "rmUp", Map.of("key", key, "ok", false, "err", why));
    }

    static void blob(ServerPlayer p, NetworkMod.Blob b) {
        if (!p.hasPermissions(2) || b.part() < 0 || b.key().length() > 200) return;
        MinecraftServer s = p.server;
        String k = b.key().substring(3);
        int bar = k.lastIndexOf('|');
        if (bar < 0) return;
        Path dir = station(s, k.substring(0, bar));
        String what = k.substring(bar + 1);
        boolean logo = what.equals("logo");
        Path to = dir == null ? null : logo ? dir.resolve("logo.png") : what.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3") ? song(dir, what) : null;
        if (to == null) { fail(p, b.key(), "Ese nombre no sirve."); return; }
        long max = logo ? MAX_LOGO : MAX_SONG;
        if ((b.total() - 1) * (long) Media.CHUNK > max) { fail(p, b.key(), logo ? "El logo pesa demasiado." : "La canción pesa más de 40 MB."); return; }
        try {
            Object[] u = UP.get(p.getUUID());
            if (b.part() == 0) {
                if (u != null) Files.deleteIfExists((Path) u[1]);
                Files.createDirectories(Radio.dir(s));
                u = new Object[]{b.key(), Files.createTempFile(Radio.dir(s), "subiendo", ".part"), 0};
                UP.put(p.getUUID(), u);
            }
            if (u == null || !u[0].equals(b.key()) || (Integer) u[2] != b.part()) { fail(p, b.key(), "Se cortó la subida. Probá de nuevo."); return; }
            Path tmp = (Path) u[1];
            Files.write(tmp, b.data(), StandardOpenOption.APPEND);
            u[2] = b.part() + 1;
            if (Files.size(tmp) > max) { fail(p, b.key(), logo ? "El logo pesa demasiado." : "La canción pesa más de 40 MB."); return; }
            if (b.part() + 1 < b.total()) return;
            UP.remove(p.getUUID());
            boolean good;
            if (logo) { byte[] h = new byte[8]; try (var in = Files.newInputStream(tmp)) { good = in.read(h) == 8 && (h[0] & 255) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G'; } }
            else good = Radio.duration(tmp) > 1000;   // it plays: an MP3 for real
            if (!good) { Files.deleteIfExists(tmp); Net.send(p, "rmUp", Map.of("key", b.key(), "ok", false, "err", logo ? "El logo no llegó bien." : "Ese archivo no es un MP3 que se pueda escuchar.")); return; }
            Files.createDirectories(dir);
            if (logo) for (String old : new String[]{"logo.jpg", "logo.jpeg"}) Files.deleteIfExists(dir.resolve(old));
            Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
            Audit.alert(p, 1, "radio", (logo ? "logo de " : "canción en ") + dir.getFileName() + (logo ? "" : ": " + to.getFileName()));
            changed(s);
            Net.send(p, "rmUp", Map.of("key", b.key(), "ok", true));
        } catch (Exception e) {
            NetworkMod.LOG.warn("radio upload failed: {}", e.toString());
            fail(p, b.key(), "No se pudo guardar en el server.");
        }
    }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        if (!p.hasPermissions(2)) return;
        MinecraftServer s = p.server;
        Path dir = station(s, Net.s(o, "st", ""));
        if (dir == null || !Files.isDirectory(dir)) return;
        try {
            switch (kind) {
                case "rmName" -> {
                    String n = clean(Net.s(o, "name", ""), 40);
                    if (!n.isEmpty()) Files.writeString(dir.resolve("name.txt"), n);
                }
                case "rmOrder" -> {
                    List<String> l = new ArrayList<>();
                    if (o.has("order")) for (JsonElement e : o.getAsJsonArray("order")) { String f = e.getAsString(); if (in(dir, f) != null && l.size() < 500) l.add(f); }
                    Files.write(dir.resolve("order.txt"), l);
                }
                case "rmDel" -> {
                    String f = Net.s(o, "f", "");
                    if (!f.isEmpty()) { Path t = in(dir, f); if (t != null && Files.isRegularFile(t, java.nio.file.LinkOption.NOFOLLOW_LINKS)) Files.delete(t); }
                    else {   // the whole station: its files (it holds no folders of ours), then itself
                        try (var fs = Files.newDirectoryStream(dir)) { for (Path t : fs) if (Files.isRegularFile(t, java.nio.file.LinkOption.NOFOLLOW_LINKS)) Files.delete(t); }
                        Files.deleteIfExists(dir);
                    }
                    Audit.alert(p, 1, "radio", "borró " + (f.isEmpty() ? "la radio " : f + " de ") + dir.getFileName());
                }
                default -> { }
            }
        } catch (Exception e) { NetworkMod.LOG.warn("radio {} failed: {}", kind, e.toString()); Fx.err(p, "RADIO", "No se pudo hacer eso en el server."); }
        changed(s);
    }

    /** Something changed: read again, forget what was held of the old files, tell everyone. */
    static void changed(MinecraftServer s) {
        Radio.scan(s);
        Radio.BYTES.clear();
        Media.RECENT.clear();   // (a song asked for a moment ago is another one now)
        for (ServerPlayer t : s.getPlayerList().getPlayers()) Radio.send(t);
    }
}
