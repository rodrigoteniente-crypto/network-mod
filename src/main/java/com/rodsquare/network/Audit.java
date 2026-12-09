package com.rodsquare.network;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Security alerts: one JSON line each in world/network-audit/alerts.log (append-only, never shown to players).
 * It records and warns; it never punishes. sev: 1 info, 2 suspicious, 3 serious.
 */
final class Audit {
    static Path dir(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("network-audit"); }

    static void alert(ServerPlayer p, int sev, String kind, String detail) { alert(p.server, p.getUUID().toString(), p.getGameProfile().getName(), sev, kind, detail); }

    static String last = "";   // (for the tests)
    static void alert(MinecraftServer s, String uuid, String name, int sev, String kind, String detail) {
        last = kind;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", System.currentTimeMillis()); m.put("sev", sev); m.put("kind", kind); m.put("uuid", uuid); m.put("name", name); m.put("detail", detail);
        String line = Net.G.toJson(m) + "\n";
        NetworkMod.LOG.warn("[seguridad] sev {} {} {}: {}", sev, kind, name, detail);
        try {
            Files.createDirectories(dir(s));
            Files.writeString(dir(s).resolve("alerts.log"), line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) { NetworkMod.LOG.warn("audit write failed: {}", e.toString()); }
    }
}
