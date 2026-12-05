package com.rodsquare.network;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Client preferences (N → AJUSTES), saved in .minecraft/network-ajustes.properties. */
public final class Settings {
    static boolean gifs = true, friendsHud = true, compass = true, sway = true;
    static float anim = 1f;   // first-person animation strength 0..1.5

    static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("network-ajustes.properties"); }

    static {
        try {
            Properties p = new Properties();
            if (Files.exists(file())) try (var in = Files.newInputStream(file())) { p.load(in); }
            gifs = Boolean.parseBoolean(p.getProperty("gifs", "true"));
            friendsHud = Boolean.parseBoolean(p.getProperty("friendsHud", "true"));
            compass = Boolean.parseBoolean(p.getProperty("compass", "true"));
            sway = Boolean.parseBoolean(p.getProperty("sway", "true"));
            anim = Math.max(0, Math.min(1.5f, Float.parseFloat(p.getProperty("anim", "1"))));
        } catch (Exception ignored) { }   // broken file: defaults
    }

    static void save() {
        Properties p = new Properties();
        p.setProperty("gifs", Boolean.toString(gifs));
        p.setProperty("friendsHud", Boolean.toString(friendsHud));
        p.setProperty("compass", Boolean.toString(compass));
        p.setProperty("sway", Boolean.toString(sway));
        p.setProperty("anim", Float.toString(anim));
        try (var out = Files.newOutputStream(file())) { p.store(out, "NETWORK"); } catch (Exception ignored) { }
    }
}
