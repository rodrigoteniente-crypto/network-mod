package com.rodsquare.network;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Server side of the generic message channel: every feature speaks JSON on one payload type
 * ("kind" + body), so adding a system doesn't mean adding a packet. Bad input is logged and dropped.
 */
public final class Net {
    static final Gson G = new Gson();

    static void send(ServerPlayer p, String kind, Object body) {
        PacketDistributor.sendToPlayer(p, new NetworkMod.Msg(kind, body instanceof String s ? s : G.toJson(body)));
    }

    static int i(JsonObject o, String k, int def) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsInt() : def; }
    static long l(JsonObject o, String k, long def) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : def; }
    static String s(JsonObject o, String k, String def) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def; }

    /** Per-player budget: 200 messages per 5 s window (a long brush stroke sends a handful of tiles). */
    static final java.util.Map<java.util.UUID, int[]> BUDGET = new java.util.HashMap<>();

    static boolean allowed(ServerPlayer p) {
        int window = p.server.getTickCount() / 100;
        int[] b = BUDGET.computeIfAbsent(p.getUUID(), k -> new int[]{window, 0});
        if (b[0] != window) { b[0] = window; b[1] = 0; }
        return ++b[1] <= 200;
    }

    static void msg(ServerPlayer p, NetworkMod.Msg m) {
        if (!allowed(p)) return;
        try {
            JsonObject o = m.json().isEmpty() ? new JsonObject() : JsonParser.parseString(m.json()).getAsJsonObject();
            switch (m.kind()) {
                case "secure" -> Loot.secure(p);
                case "spawnGo" -> Computers.go(p, l(o, "key", 0));
                case "spawnCancel" -> Computers.cancel(p);
                case "pcExtract" -> Computers.extract(p);
                case "pcFav" -> Computers.favorite(p, l(o, "key", 0));
                case "houseUp" -> Plots.levelUp(p);
                case "rank" -> rank(p);
                default -> Social.msg(p, m.kind(), o);
            }
        } catch (Exception e) {
            NetworkMod.LOG.warn("bad message {} from {}: {}", m.kind(), p.getGameProfile().getName(), e.toString());
        }
    }

    /** Ranking: diamonds brought back and secured, deaths and house level, for everyone the server knows. */
    static void rank(ServerPlayer p) {
        net.minecraft.server.MinecraftServer s = p.server;
        Loot l = Loot.get(s);
        Plots d = Plots.get(s);
        java.util.Set<java.util.UUID> all = new java.util.HashSet<>(l.progress.keySet());
        all.addAll(d.homes.keySet());
        java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (java.util.UUID u : all) {
            int[] pr = l.of(u);
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("name", Plots.name(s, u)); m.put("diamonds", pr[3]); m.put("deaths", pr[4]); m.put("level", d.level(u)); m.put("me", u.equals(p.getUUID()));
            out.add(m);
        }
        out.sort((a, b) -> Integer.compare((Integer) b.get("diamonds"), (Integer) a.get("diamonds")));
        send(p, "rank", out.size() > 60 ? out.subList(0, 60) : out);
    }
}
