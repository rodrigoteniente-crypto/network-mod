package com.rodsquare.network;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * The admin's look at what players uploaded to Immersive Paintings: each one with its picture, its name and who made it,
 * and a way to delete it. Through reflection: that mod is in the pack, not in this build.
 */
public final class Paintings {
    static final String MGR = "net.conczin.immersive_paintings.ServerPaintingManager";

    /** What there is: {id, name, author, w, h, key (its picture in network-media)}. */
    static void list(ServerPlayer p) {
        List<Object> out = new ArrayList<>();
        boolean there = true;
        try {
            Class<?> m = Class.forName(MGR);
            Map<?, ?> all = (Map<?, ?>) m.getMethod("getCustomPaintings", net.minecraft.server.MinecraftServer.class).invoke(null, p.server);
            var img = m.getMethod("getImageData", ResourceLocation.class, boolean.class);
            for (var en : all.entrySet()) {
                ResourceLocation id = (ResourceLocation) en.getKey();
                Object pt = en.getValue();
                String name = str(pt, "name", "title"), author = str(pt, "author", "owner");
                String key = "";
                try {
                    var b = (java.util.Optional<?>) img.invoke(null, id, true);
                    if (b.isEmpty()) b = (java.util.Optional<?>) img.invoke(null, id, false);
                    if (b.isPresent()) {
                        byte[] bytes = (byte[]) b.get();
                        key = Media.sha1(bytes);
                        var f = Media.dir(p.server).resolve(key);
                        if (!Files.exists(f)) { Files.createDirectories(Media.dir(p.server)); Files.write(f, bytes); }
                    }
                } catch (Exception ignored) { }
                out.add(Map.of("id", id.toString(), "name", name, "author", author, "key", key));
            }
        } catch (ClassNotFoundException e) { there = false; }
        catch (Exception e) { NetworkMod.LOG.warn("paintings list failed: {}", e.toString()); }
        Net.send(p, "ipList", Map.of("l", out, "there", there));
    }

    static void delete(ServerPlayer p, String id) {
        try {
            Class.forName(MGR).getMethod("deregisterPainting", net.minecraft.server.MinecraftServer.class, ResourceLocation.class).invoke(null, p.server, ResourceLocation.parse(id));
            Fx.sound(p, net.minecraft.sounds.SoundEvents.ITEM_FRAME_BREAK, 0.8f, 1f);
        } catch (Exception e) { NetworkMod.LOG.warn("painting delete failed: {}", e.toString()); }
        list(p);
    }

    /** A text field or getter of the painting, by any of these names. */
    static String str(Object o, String... names) {
        for (String n : names) {
            for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                try { var f = c.getDeclaredField(n); f.setAccessible(true); Object v = f.get(o); if (v != null) return v.toString(); } catch (Exception ignored) { }
                for (String mn : new String[]{n, "get" + Character.toUpperCase(n.charAt(0)) + n.substring(1)})
                    try { var mm = c.getDeclaredMethod(mn); mm.setAccessible(true); Object v = mm.invoke(o); if (v != null) return v.toString(); } catch (Exception ignored) { }
            }
        }
        return "";
    }

    /** Immersive Paintings edit, on the main thread: only on your own lot, and only with paintings you uploaded. Staff can do anything. */
    /** Yours if its spot or the wall it hangs on is in your lot (a painting on the lot's edge sits half over the street). */
    static boolean mine(ServerPlayer p, net.minecraft.world.entity.Entity e) {
        if (Plots.access(p, e.level(), e.blockPosition()) == Plots.Access.OWNER) return true;
        return e instanceof net.minecraft.world.entity.decoration.HangingEntity h && Plots.access(p, e.level(), h.getPos()) == Plots.Access.OWNER;
    }

    public static boolean refuse(net.minecraft.world.entity.player.Player pl, int id, Map<?, ?> opts) {
        if (!(pl instanceof ServerPlayer p) || Plots.staff(p)) return false;
        var e = p.level().getEntity(id);
        if (e != null && (e.level().dimension() != Plots.WORLD || !mine(p, e))) {   // only the city has lots of your own: in the lobby and the other worlds, only staff
            NetworkMod.LOG.info("cuadro rechazado: {} en {} {}", p.getGameProfile().getName(), e.blockPosition(), e instanceof net.minecraft.world.entity.decoration.HangingEntity h ? h.getPos() : "");
            Plots.no(p, "Ese cuadro no es tuyo."); return true;
        }
        try {
            Map<?, ?> all = (Map<?, ?>) Class.forName(MGR).getMethod("getCustomPaintings", net.minecraft.server.MinecraftServer.class).invoke(null, p.server);
            for (Object v : opts.values()) {
                Object pt = all.get(ResourceLocation.tryParse(String.valueOf(v)));
                if (pt != null && !p.getUUID().toString().equals(str(pt, "authorUUID"))) { Plots.no(p, "Solo podés usar tus pinturas."); return true; }
            }
        } catch (Exception ex) { return true; }   // can't check: refuse, never let it through
        return false;
    }
}
