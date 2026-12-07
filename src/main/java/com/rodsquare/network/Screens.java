package com.rodsquare.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

/** Server messages that open or feed a screen. */
final class Screens {
    static void handle(String kind, JsonElement e, JsonObject o) {
        Minecraft mc = Minecraft.getInstance();
        switch (kind) {
            case "spawns" -> mc.setScreen(new SpawnScreen(e.getAsJsonArray()));
            case "pc" -> { if (NetClient.b(o, "fresh")) WorldMap.reveal(mc); Suck.target(NetClient.d(o, "x", 0) + 0.5, NetClient.d(o, "y", 0) + 0.55, NetClient.d(o, "z", 0) + 0.5); mc.setScreen(new ComputerScreen(o)); }
            case "claimed" -> NHud.claimed(NetClient.i(o, "house", 0));
            case "uploaded" -> {
                String key = NetClient.s(o, "key", "");
                MapData.uploaded(key);
                StickerScreen.Maker.uploaded(key);
                RoomScreen.uploaded(key);   // a picture for the room
                Integer idx = MenuScreen.PENDING_SCREEN.remove(key);   // an admin's image for a city screen
                if (idx != null && idx < 0) NetClient.send("adminBank", java.util.Map.of("media", key));   // straight to the bank
                else if (idx != null) NetClient.send("adminScreen", java.util.Map.of("idx", idx, "media", key));
            }
            case "mapClan" -> MapData.clanLoad(o);
            case "mapEl" -> MapData.clanPut(o);
            case "mapDelEl" -> MapData.clanDel(o);
            case "inkTile" -> MapData.clanInk(o);
            case "locPing" -> MapScreen.ping(o);
            default -> NetworkMod.LOG.debug("unhandled message {}", kind);
        }
    }
}
