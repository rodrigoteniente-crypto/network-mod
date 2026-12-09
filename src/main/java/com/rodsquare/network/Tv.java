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
    }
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
            case "tvStart" -> start(p, pos, o.has("a") && o.get("a").getAsBoolean());
            case "tvStop" -> stop(p.getUUID(), null);
            case "tvBuy" -> buy(p);
            case "tvSelf" -> { Live v = LIVE.get(p.getUUID()); if (v != null) v.self = o.has("on") && o.get("on").getAsBoolean(); }
            case "tvLiveGet" -> tell(p);
            default -> { }
        }
    }

    static void start(ServerPlayer p, BlockPos pos, boolean audio) {
        if (!(p.level() instanceof ServerLevel l) || !(l.getBlockEntity(pos) instanceof TvBlockEntity be) || !p.getUUID().equals(be.owner)) return;
        if (p.distanceToSqr(Vec3.atCenterOf(pos)) > 12 * 12) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Acercate a tu tele para transmitir."); return; }
        stop(p.getUUID(), null);
        if (LIVE.size() >= MAX_LIVE) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Ya hay " + MAX_LIVE + " teles transmitiendo: probá en un rato."); return; }
        Live v = new Live();
        v.level = l; v.pos = pos.immutable(); v.who = p.getUUID(); v.name = p.getGameProfile().getName(); v.last = System.currentTimeMillis();
        v.audio = audio && SVC;
        if (v.audio) {
            try { v.channel = TvVoice.channel(l, v.pos, v.who, () -> v.self); } catch (Throwable t) { NetworkMod.LOG.warn("tele: sin audio ({})", t.toString()); }
            if (v.channel == null) v.audio = false;
        }
        LIVE.put(v.who, v);
        Net.send(p, "tvGo", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "a", v.audio));
        NetworkMod.LOG.info("[tele] {} transmite en {} {} {} (audio {})", v.name, pos.getX(), pos.getY(), pos.getZ(), v.audio);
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

    /** The TVs on now, to everyone (the one showing sees their badge; the owner sees them all). */
    static void broadcast(MinecraftServer s) { for (ServerPlayer t : s.getPlayerList().getPlayers()) tell(t); }
    static void tell(ServerPlayer t) {
        List<Object> l = new ArrayList<>();
        for (Live v : LIVE.values()) l.add(Map.of("x", v.pos.getX(), "y", v.pos.getY(), "z", v.pos.getZ(), "n", v.name, "a", v.audio, "d", v.level.dimension().location().toString()));
        Net.send(t, "tvLive", Map.of("l", l));
    }

    /** No picture for a while, or gone: off. */
    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 3 || LIVE.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Live v : new ArrayList<>(LIVE.values())) {
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(v.who);
            if (p == null || p.level() != v.level) stop(v.who, "Te fuiste de donde está la tele.");
            else if (now - v.last > 8000) stop(v.who, "Se cortó la imagen.");
        }
    }

    @SubscribeEvent
    public static void out(PlayerEvent.PlayerLoggedOutEvent e) { if (e.getEntity() instanceof ServerPlayer p) stop(p.getUUID(), null); }

    @SubscribeEvent
    public static void in(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p && !LIVE.isEmpty()) tell(p); }
}
