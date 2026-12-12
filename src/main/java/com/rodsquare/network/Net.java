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
    static boolean b(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsBoolean(); }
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
                case "acHello" -> AntiCheat.hello(p, o);
                case "secure" -> Loot.secure(p);
                case "radioGet" -> Radio.send(p);
                case "radioOn" -> Radio.on(p, s(o, "s", ""));
                case "rmDel", "rmName", "rmOrder" -> RadioAdmin.msg(p, m.kind(), o);
                case "chList", "chOpen", "chSeen", "chSend", "chGo", "chNew", "chAdd", "chLeave" -> Chat.msg(p, m.kind(), o);
                case "spawnGo" -> Computers.go(p, l(o, "key", 0), o.has("start") && o.get("start").getAsBoolean());
                case "spawnCancel" -> Computers.cancel(p);
                case "pcExtract" -> Computers.extract(p);
                case "pcFav" -> Computers.favorite(p, l(o, "key", 0));
                case "ipList" -> { if (p.hasPermissions(2)) Paintings.list(p); else send(p, "ipList", java.util.Map.of("l", java.util.List.of(), "there", true, "denied", true)); }   // (an admin playing as a user is still an admin here: before, the page waited forever)
                case "ipDel" -> { if (p.hasPermissions(2)) { Audit.alert(p, 1, "cuadro-borrado", s(o, "id", "")); Paintings.delete(p, s(o, "id", "")); } }
                case "pcsAll" -> { if (p.hasPermissions(2)) Computers.syncAll(p); }
                case "houseUp" -> Plots.levelUp(p, o.has("clan") && o.get("clan").getAsBoolean(), o.has("i") && o.has("j") ? Plots.key(i(o, "i", 0), i(o, "j", 0)) : null);
                case "sellLot" -> Plots.sell(p, Plots.key(i(o, "i", 0), i(o, "j", 0)), o.has("clan") && o.get("clan").getAsBoolean());
                case "buyLot" -> Plots.buy(p, Plots.key(i(o, "i", 0), i(o, "j", 0)), i(o, "x", 8), i(o, "z", 8), o.has("clan") && o.get("clan").getAsBoolean());
                case "cityMap" -> Plots.cityMap(p);
                case "goHome" -> { Long k = Plots.get(p.server).homes.get(p.getUUID()); if (k != null && !Loot.inPozo(p.level())) Plots.tp(p, p.getUUID(), k); }
                case "roomGo" -> Rooms.toCity(p);
                case "entryGo" -> Lobby.entryGo(p, s(o, "to", "city"));
                case "roomPc" -> Rooms.pc(p, Net.i(o, "quiet", 0) == 1);
                case "pcPeek" -> send(p, "pcPeek", java.util.Map.of("safe", Loot.safeDiamonds(p), "city", p.server.getLevel(Plots.WORLD) == null ? 0 : p.server.getLevel(Plots.WORLD).players().size()));
                case "quitToRoom" -> Lobby.quitToRoom(p);
                case "shopBuy" -> { if (!Social.shopOff(p, "cuadros")) Rooms.buy(p, s(o, "item", "")); }
                case "frameSet" -> Rooms.setFrame(p, i(o, "i", -1), s(o, "key", ""));
                case "rank" -> rank(p);
                case "houseView" -> Plots.houseView(p, i(o, "n", 0));
                case "aptList", "aptBuy", "aptGo" -> Apartments.msg(p, m.kind(), o);
                case "nb" -> Social.notebook(p, i(o, "on", 0) == 1);
                default -> { if (m.kind().startsWith("st") && m.kind().length() > 2 && Character.isUpperCase(m.kind().charAt(2)) || m.kind().startsWith("bag") || m.kind().startsWith("cap") || m.kind().equals("opGive")) Stickers.msg(p, m.kind(), o); else if (m.kind().startsWith("tv")) Tv.msg(p, m.kind(), o); else if (m.kind().startsWith("ck")) ChestLooks.msg(p, m.kind(), o); else if (m.kind().startsWith("rd")) Radios.msg(p, m.kind(), o); else if (m.kind().startsWith("mk")) Market.msg(p, m.kind(), o); else Social.msg(p, m.kind(), o); }   // (bag…: the backpacks; buying one did nothing)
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
        d.homes.keySet().forEach(u -> { if (!d.clanOwners.containsKey(u) && !Plots.CITY.equals(u)) all.add(u); });
        java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (java.util.UUID u : all) {
            int[] pr = l.of(u);
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("name", Plots.name(s, u)); m.put("diamonds", pr[5]); m.put("spent", pr[6]); m.put("deaths", pr[4]); m.put("level", d.size(u)); m.put("trips", pr[0]); m.put("me", u.equals(p.getUUID()));
            out.add(m);
        }
        out.sort((a, b) -> Integer.compare((Integer) b.get("diamonds"), (Integer) a.get("diamonds")));
        send(p, "rank", out.size() > 60 ? out.subList(0, 60) : out);
    }
}
