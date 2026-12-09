package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Televisions, the server's side: who is showing their screen on which TV, the pictures passed on to whoever is near it
 * (they go through here: 360p, 8 a second, JPEG), and the sound handed to the voice chat at the TV's place.
 */
final class Tv {
    static final int PRICE = 30, MAX_LIVE = 4;
    /** How far the picture is sent, and how far the sound is heard (blocks). */
    static final double SEE = 48, HEAR = 32;
    /** The voice chat is there (it carries the sound). Its classes are only touched when it is. */
    static final boolean SVC = net.neoforged.fml.ModList.get().isLoaded("voicechat");

    static final class Live {
        ServerLevel level;
        BlockPos pos;
        UUID who;
        String name;
        boolean audio;
        long last, win;
        int bytes;
        Object channel;
        /** The one showing hears their TV too: only when what is taken from their PC leaves the game out (or it would go round and round). */
        volatile boolean self;
        /** What they say it is (set before showing), since when, and how many pictures a second they send. */
        String title = "";
        long since;
        int fps;
        /** Staff watching it from their notebook, wherever they are. */
        final java.util.Set<UUID> watch = new java.util.HashSet<>();
    }
    /** Pictures a second: what the staff can choose, and what a new transmission starts with (kept in the world's folder). */
    static final int[] FPS = {4, 8, 12, 16, 24, 30};
    static int fpsDef = -1;
    static java.nio.file.Path fpsFile(MinecraftServer s) { return s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("network-tele.txt"); }
    static int fpsDef(MinecraftServer s) {
        if (fpsDef < 0) try { fpsDef = Integer.parseInt(java.nio.file.Files.readString(fpsFile(s)).trim()); } catch (Exception e) { fpsDef = 24; }
        return fpsDef;
    }
    static int fps(int f) { int best = FPS[0]; for (int v : FPS) if (Math.abs(v - f) < Math.abs(best - f)) best = v; return best; }
    /** One at a time per person. */
    static final Map<UUID, Live> LIVE = new LinkedHashMap<>();

    /** Touched: its owner gets its menu; anyone else, whose it is. */
    static void use(ServerPlayer p, BlockPos pos) {
        if (!(p.level().getBlockEntity(pos) instanceof TvBlockEntity be)) return;
        if (be.owner == null) { be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); be.setChanged(); }
        if (!p.getUUID().equals(be.owner)) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Es la tele de " + be.ownerName + "."); return; }
        Live v = LIVE.get(p.getUUID());
        Net.send(p, "tvOpen", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "live", v != null && v.pos.equals(pos)));
    }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        BlockPos pos = new BlockPos(Net.i(o, "x", 0), Net.i(o, "y", 0), Net.i(o, "z", 0));
        switch (kind) {
            case "tvStart" -> start(p, pos, o.has("a") && o.get("a").getAsBoolean(), Net.s(o, "t", ""));
            case "tvUse" -> { if (p.distanceToSqr(Vec3.atCenterOf(pos)) < 8 * 8) use(p, pos); }   // (touched anywhere on its screen, not only its foot)
            case "tvFps" -> {   // staff: this one's pictures a second
                if (!op(p)) return;
                Live v = byName(Net.s(o, "who", ""));
                if (v == null) return;
                v.fps = fps(Net.i(o, "f", 24));
                ServerPlayer sp = p.server.getPlayerList().getPlayer(v.who);
                if (sp != null) Net.send(sp, "tvFps", Map.of("f", v.fps));
                broadcast(p.server);
            }
            case "tvFpsDef" -> {   // staff: what the next ones start with
                if (!op(p)) return;
                fpsDef = fps(Net.i(o, "f", 24));
                try { java.nio.file.Files.writeString(fpsFile(p.server), Integer.toString(fpsDef)); } catch (Exception ignored) { }
                broadcast(p.server);
            }
            case "tvWatch" -> {   // staff: its pictures to your notebook too, from anywhere (one at a time)
                for (Live v : LIVE.values()) v.watch.remove(p.getUUID());
                Live v = byName(Net.s(o, "who", ""));
                if (v != null && op(p)) v.watch.add(p.getUUID());
            }
            case "tvUnwatch" -> { for (Live v : LIVE.values()) v.watch.remove(p.getUUID()); }
            case "tvCut" -> {   // TVS EN VIVO: off, by the one showing or by the staff
                Live v = byName(Net.s(o, "who", ""));
                if (v == null) return;
                if (v.who.equals(p.getUUID())) stop(v.who, null);
                else if (op(p)) { stop(v.who, "El staff cortó tu transmisión."); NetworkMod.LOG.info("[tele] {} cortó la transmisión de {}", p.getGameProfile().getName(), v.name); }
            }
            case "tvHouse" -> house(p, byName(Net.s(o, "who", "")));
            case "tvStop" -> stop(p.getUUID(), null);
            case "tvBuy" -> buy(p);
            case "tvSelf" -> { Live v = LIVE.get(p.getUUID()); if (v != null) v.self = o.has("on") && o.get("on").getAsBoolean(); }
            case "tvLiveGet" -> tell(p);
            default -> { }
        }
    }

    /** The staff, as the notebook shows them (an op, even one playing as a player). */
    static boolean op(ServerPlayer p) { return p.hasPermissions(2); }

    static Live byName(String who) { for (Live v : LIVE.values()) if (v.who.toString().equals(who)) return v; return null; }

    static void start(ServerPlayer p, BlockPos pos, boolean audio, String title) {
        if (!(p.level() instanceof ServerLevel l) || !(l.getBlockEntity(pos) instanceof TvBlockEntity be) || !p.getUUID().equals(be.owner)) return;
        if (p.distanceToSqr(Vec3.atCenterOf(pos)) > 12 * 12) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Acercate a tu tele para transmitir."); return; }
        stop(p.getUUID(), null);
        if (LIVE.size() >= MAX_LIVE) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Ya hay " + MAX_LIVE + " teles transmitiendo: probá en un rato."); return; }
        Live v = new Live();
        v.level = l; v.pos = pos.immutable(); v.who = p.getUUID(); v.name = p.getGameProfile().getName(); v.last = v.since = System.currentTimeMillis();
        v.title = title.replaceAll("[\\p{Cntrl}§]", "").trim();
        if (v.title.length() > 40) v.title = v.title.substring(0, 40);
        v.fps = fpsDef(p.server);
        v.audio = audio && SVC;
        if (v.audio) {
            try { v.channel = TvVoice.channel(l, v.pos, v.who, () -> v.self); } catch (Throwable t) { NetworkMod.LOG.warn("tele: sin audio ({})", t.toString()); }
            if (v.channel == null) v.audio = false;
        }
        LIVE.put(v.who, v);
        Net.send(p, "tvGo", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "a", v.audio, "f", v.fps));
        NetworkMod.LOG.info("[tele] {} transmite en {} {} {} (audio {}): {}", v.name, pos.getX(), pos.getY(), pos.getZ(), v.audio, v.title);
        broadcast(p.server);
    }

    /** Off (why: said to the one who was showing; null when they asked). */
    static void stop(UUID who, String why) {
        Live v = LIVE.remove(who);
        if (v == null) return;
        ServerPlayer p = v.level.getServer().getPlayerList().getPlayer(who);
        if (p != null) Net.send(p, "tvEnd", Map.of("why", why == null ? "" : why));
        NetworkMod.LOG.info("[tele] {} dejó de transmitir", v.name);
        broadcast(v.level.getServer());
    }

    static void removed(Level level, BlockPos pos) {
        for (Live v : new ArrayList<>(LIVE.values())) if (v.level == level && v.pos.equals(pos)) stop(v.who, "Se sacó la tele.");
    }

    /** A piece of a picture from the one showing: on to everyone near the TV (not back to them: they see theirs straight). */
    static void frame(ServerPlayer p, NetworkMod.TvFrame f) {
        Live v = LIVE.get(p.getUUID());
        if (v == null || v.pos.asLong() != f.pos() || p.level() != v.level) return;
        long now = System.currentTimeMillis();
        if (now - v.win > 1000) { v.win = now; v.bytes = 0; }
        v.bytes += f.data().length;
        if (v.bytes > 1_600_000) return;   // (far more than 360p at 24 a second: not passed on)
        v.last = now;
        Vec3 c = Vec3.atCenterOf(v.pos);
        for (ServerPlayer t : v.level.players()) if (t != p && t.distanceToSqr(c) < SEE * SEE) PacketDistributor.sendToPlayer(t, f);
        for (UUID u : v.watch) {   // and to the staff watching from their notebook (once: not twice to one who is also near)
            ServerPlayer t = p.server.getPlayerList().getPlayer(u);
            if (t != null && t != p && (t.level() != v.level || t.distanceToSqr(c) >= SEE * SEE)) PacketDistributor.sendToPlayer(t, f);
        }
    }

    /** 20 ms of sound (Opus): into the voice chat, at the TV. */
    static void audio(ServerPlayer p, NetworkMod.TvAudio a) {
        Live v = LIVE.get(p.getUUID());
        if (v == null || !v.audio || v.channel == null || v.pos.asLong() != a.pos() || a.data().length > 1500) return;
        try { TvVoice.send(v.channel, a.data()); } catch (Throwable t) { v.audio = false; }
    }

    static void buy(ServerPlayer p) {
        int have = Loot.safeDiamonds(p);
        if (p.getInventory().getFreeSlot() < 0) { Stickers.say(p, false, "Tenés el inventario lleno: hacé un lugar."); return; }
        if (!Loot.paySafe(p, PRICE)) { Stickers.say(p, false, "La tele cuesta " + PRICE + " diamantes y tenés " + have + " guardados (encima y en los cofres de tu casa)."); return; }
        p.getInventory().add(new ItemStack(NetworkMod.TV_ITEM.get()));
        Stickers.say(p, true, "¡Tu tele! Ponela en tu casa y tocala para transmitir tu pantalla.");
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.4f);
        NetworkMod.LOG.info("[tele] {} compró una tele", p.getGameProfile().getName());
    }

    /** The TVs on now, to everyone: where, whose, its title, since when, how many are near, and the one showing's numbers (for TVS EN VIVO). */
    static void broadcast(MinecraftServer s) {
        List<Object> l = new ArrayList<>();
        long now = System.currentTimeMillis();
        Plots pd = Plots.get(s);
        Social so = Social.get(s);
        for (Live v : LIVE.values()) {
            Vec3 c = Vec3.atCenterOf(v.pos);
            int near = 0;
            for (ServerPlayer t : v.level.players()) if (!t.getUUID().equals(v.who) && t.distanceToSqr(c) < SEE * SEE) near++;
            int[] pr = Loot.get(s).of(v.who);
            Long home = pd.homes.get(v.who);
            Social.Clan cl = so.clanOf(v.who);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("x", v.pos.getX()); m.put("y", v.pos.getY()); m.put("z", v.pos.getZ()); m.put("n", v.name); m.put("u", v.who.toString()); m.put("a", v.audio);
            m.put("d", v.level.dimension().location().toString()); m.put("t", v.title); m.put("ago", (now - v.since) / 1000); m.put("near", near); m.put("f", v.fps);
            m.put("exp", pr[0]); m.put("dia", pr[3]); m.put("deaths", pr[4]); m.put("lots", pd.lotsOf(v.who)); m.put("size", pd.size(v.who)); m.put("lvl", home == null ? 0 : pd.lvl(home));
            m.put("clan", cl == null ? "" : cl.name);
            l.add(m);
        }
        Map<String, Object> out = Map.of("l", l, "fd", fpsDef(s));
        for (ServerPlayer t : s.getPlayerList().getPlayers()) Net.send(t, "tvLive", out);
    }
    static void tell(ServerPlayer t) { broadcast(t.server); }

    /** TVS EN VIVO: the house the TV stands in, as HouseView draws it (without what its chests hold), and where the TV is in it. */
    static void house(ServerPlayer p, Live v) {
        if (v == null) return;
        Long k = Plots.lotAt(v.pos);
        ServerLevel l = p.server.getLevel(Plots.WORLD);
        UUID owner = k == null ? null : Plots.get(p.server).lots.get(k);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("who", v.who.toString());
        if (k != null && l != null && v.level == l && owner != null) {
            out.putAll(Plots.lotView(l, owner, k, false));
            out.put("lots", 1); out.put("n", 0);
        }
        Net.send(p, "tvHouse", out);
    }

    /** No picture for a while, or gone: off. */
    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 3 || LIVE.isEmpty()) return;
        if (e.getServer().getTickCount() % 100 == 3) broadcast(e.getServer());   // (how many are near, and for how long: fresh every 5 s)
        long now = System.currentTimeMillis();
        for (Live v : new ArrayList<>(LIVE.values())) {
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(v.who);
            if (p == null || p.level() != v.level) stop(v.who, "Te fuiste de donde está la tele.");
            else if (now - v.last > 8000) stop(v.who, "Se cortó la imagen.");
        }
    }

    @SubscribeEvent
    public static void out(PlayerEvent.PlayerLoggedOutEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        for (Live v : LIVE.values()) v.watch.remove(p.getUUID());
        stop(p.getUUID(), null);
    }

    /** Off the moment you leave the TV's world (the city): not a second later. */
    @SubscribeEvent
    public static void away(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && LIVE.containsKey(p.getUUID())) stop(p.getUUID(), "Te fuiste de la ciudad: se cortó la transmisión.");
    }

    @SubscribeEvent
    public static void in(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p && !LIVE.isEmpty()) tell(p); }
}
