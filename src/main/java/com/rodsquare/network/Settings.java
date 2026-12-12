package com.rodsquare.network;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Client preferences (N → AJUSTES), saved in .minecraft/network-ajustes.properties. */
public final class Settings {
    static String chatWallOff = "";   // the stickers left out of the chat's wallpaper, "|" between
    static boolean chatWall = true, gifs = true, friendsHud = true, compass = true, sway = true;
    /** The soft light of the city's lamps and screens (0.70): off for a slow computer. */
    static boolean cityLights = true;
    static boolean sgTuned, langSet, asUser;
    static boolean body = false;
    static boolean hideArmor = true;   // in the city, nobody's armour is drawn (on your screen only): the shirts show   // First Person Model: your own body when you look down
    static int keys = 0xFFFF1F3D, accent = 0xFFFF1F3D;   // the notebook's lit keys; the interface's accent
    static float anim = 1f;   // first-person animation strength 0..1.5

    static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-ajustes.properties"); }

    static {
        try {
            Properties p = new Properties();
            if (Files.exists(file())) try (var in = Files.newInputStream(file())) { p.load(in); }
            gifs = Boolean.parseBoolean(p.getProperty("gifs", "true"));
            cityLights = Boolean.parseBoolean(p.getProperty("cityLights", "true"));
            friendsHud = Boolean.parseBoolean(p.getProperty("friendsHud", "true"));
            chatWall = Boolean.parseBoolean(p.getProperty("chatWall", "true"));
            chatWallOff = p.getProperty("chatWallOff", "");
            compass = Boolean.parseBoolean(p.getProperty("compass", "true"));
            sway = Boolean.parseBoolean(p.getProperty("sway", "true"));
            hideArmor = Boolean.parseBoolean(p.getProperty("hideArmor", "true"));
            body = p.getProperty("body2") != null && Boolean.parseBoolean(p.getProperty("body", "false"));   // off unless chosen again since it went off for everyone
            sgTuned = Boolean.parseBoolean(p.getProperty("sgTuned2", "false"));
            langSet = Boolean.parseBoolean(p.getProperty("langSet", "false"));
            asUser = Boolean.parseBoolean(p.getProperty("asUser", "false"));
            keys = 0xFF000000 | Integer.parseInt(p.getProperty("keys", "FF1F3D"), 16);
            accent = 0xFF000000 | Integer.parseInt(p.getProperty("accent", "FF1F3D"), 16);
            if ((keys & 0xFFFFFF) == 0xFF0000) keys = 0xFFFF1F3D;   // 0.72: back to the house red (0.70 and 0.71 had made the default pure red)
            if ((accent & 0xFFFFFF) == 0xFF0000) accent = 0xFFFF1F3D;
            anim = Math.max(0, Math.min(1.5f, Float.parseFloat(p.getProperty("anim", "1"))));
        } catch (Exception ignored) { }   // broken file: defaults
    }

    static void save() {
        Properties p = new Properties();
        p.setProperty("gifs", Boolean.toString(gifs));
        p.setProperty("cityLights", Boolean.toString(cityLights));
        p.setProperty("friendsHud", Boolean.toString(friendsHud));
        p.setProperty("chatWall", Boolean.toString(chatWall));
        p.setProperty("chatWallOff", chatWallOff);
        p.setProperty("compass", Boolean.toString(compass));
        p.setProperty("sway", Boolean.toString(sway));
        p.setProperty("hideArmor", Boolean.toString(hideArmor));
        p.setProperty("body", Boolean.toString(body));
        p.setProperty("body2", "1");
        p.setProperty("sgTuned2", Boolean.toString(sgTuned));
        p.setProperty("langSet", Boolean.toString(langSet));
        p.setProperty("asUser", Boolean.toString(asUser));
        p.setProperty("keys", Integer.toHexString(keys & 0xFFFFFF));
        p.setProperty("accent", Integer.toHexString(accent & 0xFFFFFF));
        p.setProperty("anim", Float.toString(anim));
        try (var out = Files.newOutputStream(file())) { p.store(out, "NETWORK"); } catch (Exception ignored) { }
    }
}
