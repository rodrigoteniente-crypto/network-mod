package com.rodsquare.network;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client side of the JSON message channel: keeps what the server told us (friends, clan, terminals, progress,
 * admin overrides) and reacts to events (spawn list, terminal screen, extraction, death, securing).
 */
public final class NetClient {
    static final Gson G = new Gson();

    static JsonObject social = new JsonObject(), me = new JsonObject(), roomState = new JsonObject(), roomPc = new JsonObject(), cityMap = new JsonObject();
    static long cityMapAt, arriveAt, pozoAt, liftCallAt, liftLeaves, liftUpAt, liftDownAt, riseAt;
    static int riseTo, pozoMode, liftState;
    static long liftUntil;
    /** You are on the entry menu: the city from the air behind it, nothing of the game's HUD. */
    static boolean entryOn;
    /** The operator looking at everything as a player who is not one (the screens and the uniform; the server still knows). */
    static boolean asUser = Settings.asUser;
    /** The admin's image bank (media keys). */
    static final java.util.List<String> bank = new java.util.ArrayList<>();
    /** The last chat lines, for the screens that show the chat: {name, text}. */
    static final java.util.ArrayDeque<String[]> chat = new java.util.ArrayDeque<>();
    /** What everybody is doing, newest last: the ticker around the square. */
    static final java.util.ArrayDeque<JsonObject> feed = new java.util.ArrayDeque<>();
    static int feedVer;
    /** Diamonds in the chests on your lots (the server counts them every 5 s): they count as yours to spend. */
    static int chestDia;
    /** The stickers of the crafting table you opened: {key, design, turn}. They go round its window. */
    static final java.util.List<Object[]> CRAFT_ST = new java.util.ArrayList<>();
    static void say(String name, String text) { chat.addLast(new String[]{name, text}); while (chat.size() > 30) chat.removeFirst(); }
    static volatile boolean cityDirty;
    static String arriveKind = "city";
    static JsonArray pcsAll = new JsonArray();
    static JsonArray pcs = new JsonArray(), near = new JsonArray(), rank = new JsonArray();
    static long nearAt;
    static final Map<String, String> screens = new HashMap<>(), cfg = new HashMap<>();
    static float signal;
    static long signalAt;
    static int lastLost;
    static boolean lastPozo;
    static long diedAt, suckAt, securedAt;
    static double suckX, suckY, suckZ;

    static void send(String kind, Object body) {
        PacketDistributor.sendToServer(new NetworkMod.Msg(kind, body == null ? "" : body instanceof String s ? s : G.toJson(body)));
    }

    static int i(JsonObject o, String k, int def) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsInt() : def; }
    static long l(JsonObject o, String k, long def) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : def; }
    static double d(JsonObject o, String k, double def) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : def; }
    static String s(JsonObject o, String k, String def) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def; }
    static boolean b(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsBoolean(); }
    static JsonArray arr(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray(); }
    static JsonObject obj(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null; }

    static void msg(NetworkMod.Msg m) {
        JsonElement e;
        try { e = m.json().isEmpty() ? JsonNull.INSTANCE : JsonParser.parseString(m.json()); }
        catch (Exception ex) { NetworkMod.LOG.warn("bad server message {}", m.kind()); return; }
        Minecraft.getInstance().execute(() -> {
            try { handle(m.kind(), e); } catch (Exception ex) { NetworkMod.LOG.warn("message {} failed: {}", m.kind(), ex.toString()); }
        });
    }

    static void handle(String kind, JsonElement e) {
        Minecraft mc = Minecraft.getInstance();
        JsonObject o = e.isJsonObject() ? e.getAsJsonObject() : null;
        long now = Util.getMillis();
        switch (kind) {
            case "social" -> { social = o; MapData.track(o); }
            case "tvOpen", "tvGo", "tvEnd", "tvLive", "tvFps", "tvHouse", "tvSeat", "tvUnseat" -> TvClient.msg(kind, o);
            case "ckMine", "ckAll", "ckLook" -> ChestSkin.msg(kind, o);
            case "rdOpen" -> RadioMenu.open(o);
            case "rdSrc" -> RadioSpeakers.sources(o);
            case "me" -> me = o;
            case "lotWalls" -> Plots.wallsClient(arr(o, "l"));
            case "lotWall" -> Plots.wallClient(o.get("x0").getAsDouble(), o.get("z0").getAsDouble(), o.get("x1").getAsDouble(), o.get("z1").getAsDouble());
            case "radio" -> RadioClient.onList(o);
            case "rmUp" -> RadioMaker.answered(o);
            case "radioNear" -> { java.util.UUID u = java.util.UUID.fromString(s(o, "u", "")); String st = s(o, "s", ""); if (st.isEmpty()) RadioClient.OTHERS.remove(u); else RadioClient.OTHERS.put(u, st); }
            case "houseView" -> HouseView.onData(o);
            case "apts" -> { boolean first = AptView.data == null; AptView.data = o; if (first && mc.screen instanceof MenuScreen ms && MenuScreen.casaTab == 3) ms.reb(); }
            case "cityPic" -> WorldMap.cityPicture(o);
            case "st" -> StickerScreen.onState(o);
            case "mk" -> MarketScreen.state = o;
            case "stWon" -> { StickerScreen.tab = StickerScreen.CAPSULA; mc.setScreen(new StickerScreen()); StickerScreen.wonId = i(o, "id", 0); StickerScreen.wonCap = i(o, "cap", 0); StickerScreen.wonX = o.has("x") ? o.getAsJsonObject("x") : null; StickerScreen.wonAt = now; }   // (after: the screen it leaves clears an old one)
            case "stW" -> StickerFx.put(o);
            case "stWOne" -> StickerScreen.wOne(o);
            case "chList" -> ChatScreen.list(o);
            case "chHist" -> ChatScreen.hist(o);
            case "chMsg" -> ChatScreen.got(o);
            case "chMade" -> { ChatScreen.cur = s(o, "id", ""); send("chOpen", java.util.Map.of("id", ChatScreen.cur)); if (mc.screen instanceof ChatScreen cs) { cs.mode = 0; mc.setScreen(new ChatScreen()); } }
            case "stChests" -> StickerScreen.chests(o);
            case "stHome" -> StickerScreen.home(o);
            case "stWAll" -> { StickerFx.WORLD.clear(); StickerFx.DBL.clear(); for (var en : arr(o, "list")) StickerFx.put(en.getAsJsonObject()); }
            case "craftSt" -> { CRAFT_ST.clear(); for (var ce : arr(o, "l")) { var c = ce.getAsJsonObject(); CRAFT_ST.add(new Object[]{s(c, "k", ""), i(c, "i", 0), (float) d(c, "r", 0)}); } }
            case "stHold" -> { StickerScreen.hold = o; }
            case "stSay" -> { StickerScreen.said = s(o, "text", ""); StickerScreen.saidOk = b(o, "ok"); StickerScreen.saidAt = now; }
            case "stOpen" -> { StickerScreen.from = i(o, "slot", -1); StickerScreen.tab = StickerScreen.PEGAR; mc.setScreen(new StickerScreen()); }
            case "stNb" -> { var u = java.util.UUID.fromString(s(o, "u", "")); StickerFx.NOTEBOOKS.put(u, StickerScreen.placed(arr(o, "list"))); StickerFx.BAGS.put(u, StickerScreen.placed(arr(o, "bag"))); StickerFx.SHIRTS.put(u, StickerScreen.placed(arr(o, "shirt"))); StickerFx.PANTS.put(u, StickerScreen.placed(arr(o, "pants"))); StickerFx.LOOKS.put(u, i(o, "look", 1)); StickerFx.BAGM.put(u, i(o, "bagm", 0)); JsonArray sk = arr(o, "skin"); if (sk.size() == 2) StickerFx.SKINS.put(u, new int[]{sk.get(0).getAsInt(), sk.get(1).getAsInt()}); JsonArray ns = arr(o, "nbs"); if (ns.size() == 2) StickerFx.NBSTYLE.put(u, new int[]{ns.get(0).getAsInt(), ns.get(1).getAsInt()});  StickerFx.NAMESTYLE.put(u, i(o, "nm", 0)); }
            case "op" -> { java.util.UUID u = java.util.UUID.fromString(s(o, "u", "")); if (b(o, "on")) Uniform.OPS.add(u); else Uniform.OPS.remove(u); }
            case "nb" -> { java.util.UUID u = java.util.UUID.fromString(s(o, "u", "")); if (b(o, "on")) Laptop.OPEN.add(u); else Laptop.OPEN.remove(u); }
            case "pcs" -> pcs = e.getAsJsonArray();
            case "pcsAll" -> pcsAll = e.getAsJsonArray();
            case "ipList" -> { StickerScreen.paintings = o; }
            case "pcsNear" -> { near = e.getAsJsonArray(); nearAt = now; }
            case "grow" -> PlotHolo.grow(i(o, "i", 0), i(o, "j", 0), i(o, "from", 8), i(o, "to", 10));
            case "rank" -> { rank = e.getAsJsonArray(); }
            case "sig" -> { signal = (float) d(o, "s", 0); signalAt = now; }
            case "screens" -> { screens.clear(); o.entrySet().forEach(en -> screens.put(en.getKey(), en.getValue().getAsString())); }
            case "cfg" -> { cfg.clear(); o.entrySet().forEach(en -> cfg.put(en.getKey(), en.getValue().getAsString())); WorldMap.recolor(); CityPlan.setExtras(cfg.get("extras")); }
            case "died" -> { lastLost = i(o, "lost", 0); lastPozo = b(o, "pozo"); diedAt = now; }
            case "suck" -> { suckAt = now; suckX = d(o, "x", 0); suckY = d(o, "y", 0); suckZ = d(o, "z", 0); Suck.target(suckX, suckY, suckZ); if (mc.screen != null) mc.setScreen(null); }
            case "secured" -> { securedAt = now; Loading.start("GUARDANDO EN TU CASA", Ui.BONE, 2600, i(o, "n", 0) + " objetos guardados · viaje " + i(o, "exp", 0)); }
            case "back" -> Loading.start("REGRESANDO A NETWORK", Ui.BONE, 2400, null);
            case "load" -> Loading.start(s(o, "title", "CARGANDO"), 0xFF000000 | i(o, "color", 0xD8C8A8), i(o, "ms", 2200), null);
            case "roomState" -> roomState = o;
            case "roomPc" -> {   // your PC's data: it opens, or refreshes if it is already open
                roomPc = o; entryOn = b(o, "entry");
                if (mc.screen instanceof RoomScreen rs) rs.refresh(); else if (now - MenuScreen.stayAt > 3000) mc.setScreen(new RoomScreen());   // (not while buying a picture from MI CASA)
            }
            case "pcPeek" -> { if (roomPc == null) roomPc = new JsonObject(); roomPc.addProperty("safe", i(o, "safe", 0)); roomPc.addProperty("city", i(o, "city", 0)); }
            case "framePick" -> RoomScreen.pick(i(o, "i", 0));
            case "cityMap" -> { cityMap = o; cityMapAt = now; }
            case "cityDirty" -> cityDirty = true;
            case "arrive" -> { arriveAt = now; arriveKind = s(o, "kind", "city"); }
            case "pozoFall" -> { pozoAt = now; pozoMode = 0; }
            case "pozoRise" -> { pozoAt = now; pozoMode = b(o, "wait") ? 2 : 1; }
            case "lift" -> { liftState = i(o, "state", 0); liftUntil = now + i(o, "ms", 0); }
            case "bank" -> { bank.clear(); e.getAsJsonArray().forEach(x -> bank.add(x.getAsString())); }
            case "kickChat" -> say(s(o, "user", ""), s(o, "text", ""));
            case "chestDia" -> chestDia = i(o, "n", 0);
            case "dia" -> { chestDia = i(o, "chest", chestDia); if (roomPc != null) { roomPc.addProperty("safe", i(o, "safe", 0)); roomPc.addProperty("have", i(o, "have", 0)); } if (me != null) me.addProperty("safe", i(o, "safe", 0)); }   // right after paying
            case "feed" -> { if (b(o, "all")) feed.clear(); arr(o, "l").forEach(x -> { if (x.isJsonObject()) feed.addLast(x.getAsJsonObject()); }); while (feed.size() > 40) feed.removeFirst(); feedVer++; }
            case "liftCall" -> { liftCallAt = now; liftLeaves = now + i(o, "ms", 5000); }
            case "liftUp" -> liftUpAt = now;
            case "liftDown" -> { liftDownAt = now; if (mc.screen != null) mc.setScreen(null); }
            case "rise" -> { riseAt = now; riseTo = i(o, "to", 64); }
            case "riseEnd" -> riseAt = 0;
            case "fresh" -> {   // the admin started over as a new player: the tutorials and the room's first look come back
                for (int k = 0; k <= 1; k++) try { java.nio.file.Files.deleteIfExists(TutorialScreen.file(k)); } catch (Exception ignored) { }
                try { java.nio.file.Files.deleteIfExists(NHud.file()); } catch (Exception ignored) { }
                NHud.step = -1; NHud.pcOpened = false; NHud.mapOpened = false; NHud.spotStep = -1;
                ClientEvents.wasRoom = false;
                if (mc.screen != null) mc.setScreen(null);
            }
            default -> Screens.handle(kind, e, o);
        }
    }

    static void blob(NetworkMod.Blob b) { Minecraft.getInstance().execute(() -> { if (b.key().startsWith("r:")) RadioClient.receive(b); else Images.receive(b); }); }
}
