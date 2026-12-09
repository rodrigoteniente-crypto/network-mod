package com.rodsquare.network;

import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * The diamond ledger: every diamond the server takes (a payment) or gives (a sale, a refund, an admin gift), one JSON
 * line each in world/network-audit/ledger.log, appended and flushed to disk at once. Each line carries the SHA-256
 * of the one before and of itself, so a line changed, removed or slipped in later breaks the chain (verify()).
 * Diamonds mined in the pozo are not the server's doing: they are not here (the alerts watch those).
 * And every change of money is saved together, inventories and lots, at the end of its tick (Persist).
 */
final class Ledger {
    static long seq = -1;
    static String prev = "";

    static Path file(MinecraftServer s) { return Audit.dir(s).resolve("ledger.log"); }

    /** Where the chain stands: read once, from the file's last line. */
    static void load(MinecraftServer s) {
        if (seq >= 0) return;
        seq = 0; prev = "0".repeat(64);
        try {
            Path f = file(s);
            if (!Files.exists(f)) return;
            List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
            for (int i = lines.size() - 1; i >= 0; i--) {
                String l = lines.get(i).trim();
                if (l.isEmpty()) continue;
                var o = com.google.gson.JsonParser.parseString(l).getAsJsonObject();
                seq = o.get("seq").getAsLong(); prev = o.get("hash").getAsString();
                return;
            }
        } catch (Exception e) { Audit.alert(s, "", "servidor", 3, "ledger-ilegible", "no se pudo leer la última línea del ledger: " + e); }
    }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    /**
     * One movement: amount > 0 the server gave diamonds, < 0 it took them. before/after: the player's saved diamonds
     * (carried and in their chests) around it. result "ok" or why it was refused.
     */
    static synchronized void record(ServerPlayer p, String op, int amount, int before, int after, String result, String detail) {
        MinecraftServer s = p.server;
        load(s);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seq", seq + 1);
        m.put("tx", UUID.randomUUID().toString());
        m.put("t", System.currentTimeMillis());
        m.put("uuid", p.getUUID().toString());
        m.put("name", p.getGameProfile().getName());
        m.put("op", op);
        m.put("amount", amount);
        m.put("before", before);
        m.put("after", after);
        m.put("from", amount < 0 ? "jugador" : "servidor");
        m.put("to", amount < 0 ? "servidor" : "jugador");
        m.put("result", result);
        m.put("detail", detail);
        m.put("caller", caller());
        m.put("prev", prev);
        String body = Net.G.toJson(m);
        String hash = sha256(body);
        m.put("hash", hash);
        String line = Net.G.toJson(m) + "\n";
        try {
            Files.createDirectories(Audit.dir(s));
            try (FileChannel ch = FileChannel.open(file(s), StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE)) {
                ch.write(ByteBuffer.wrap(line.getBytes(StandardCharsets.UTF_8)));
                ch.force(false);   // on the disk before the game goes on
            }
            seq++; prev = hash;
        } catch (Exception e) { Audit.alert(p, 3, "ledger-escritura", "no se pudo escribir el movimiento " + op + " " + amount + ": " + e); }
        if (amount != 0 && !"rechazado".equals(result)) Persist.soon(p);
        if (amount > 0 && "ok".equals(result)) Watch.explain(p.getUUID(), amount);   // what the server gave is not a mystery
    }

    /** Which of our classes asked (the first frame outside the money code). */
    static String caller() {
        return StackWalker.getInstance().walk(st -> st.map(f -> f.getClassName().replace("com.rodsquare.network.", "") + "." + f.getMethodName())
            .filter(n -> !n.startsWith("Ledger.") && !n.startsWith("Loot.paySafe") && !n.startsWith("Loot.takeChests") && !n.startsWith("Plots.pay") && !n.startsWith("Plots.giveSafe") && !n.startsWith("Stickers.give") && !n.startsWith("Money."))
            .findFirst().orElse("?"));
    }

    /** The chain checked from the first line: null if whole, else where it breaks and why. */
    static String verify(MinecraftServer s) {
        try {
            Path f = file(s);
            if (!Files.exists(f)) return null;
            String p = "0".repeat(64);
            long n = 0;
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                if (l.isBlank()) continue;
                var o = com.google.gson.JsonParser.parseString(l).getAsJsonObject();
                n++;
                if (o.get("seq").getAsLong() != n) return "línea " + n + ": número " + o.get("seq").getAsLong() + " (falta o sobra una)";
                if (!o.get("prev").getAsString().equals(p)) return "línea " + n + ": no sigue a la anterior";
                String h = o.remove("hash").getAsString();
                if (!sha256(Net.G.toJson(o)).equals(h)) return "línea " + n + ": fue modificada";
                p = h;
            }
            return null;
        } catch (Exception e) { return "no se pudo leer: " + e; }
    }

    @SubscribeEvent
    public static void started(net.neoforged.neoforge.event.server.ServerStartedEvent e) {
        seq = -1; load(e.getServer());
        String bad = verify(e.getServer());
        if (bad != null) Audit.alert(e.getServer(), "", "servidor", 3, "ledger-roto", "la cadena del ledger está rota: " + bad);
    }
}
