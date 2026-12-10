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
        /** Its owner's other TVs near it: they show it too (and sound, each with its own voice). */
        final List<BlockPos> mirrors = new ArrayList<>();
        final List<Object> mirrorCh = new ArrayList<>();
        List<BlockPos> all() { List<BlockPos> a = new ArrayList<>(); a.add(pos); a.addAll(mirrors); return a; }
        /** MODO JUEGO: 0 off, else how many play (2-4); who sits in seats 2.. (seat 1 is the one showing). */
        int game;
        final UUID[] seats = new UUID[4];
        /** The pictures a second it had before a game elsewhere slowed it down. */
        int fpsWas;
        /** Staff watching it from their notebook, wherever they are. */
        final java.util.Set<UUID> watch = new java.util.HashSet<>();
        /** Only the CI's photos set it: one made up for them, kept on with nobody behind it. */
        boolean shot;
    }
    /** Pictures a second: what the staff can choose, and what a new transmission starts with (kept in the world's folder). */
    static final int[] FPS = {4, 8, 12, 16, 24, 30};
    /** The staff's settings (OP · AJUSTES in TVS EN VIVO), kept in the world's folder: the next ones' pictures a second, how far the sound and the picture go, how many show at once, and on how many TVs each. */
    static final String[] CFG_KEY = {"fps", "hear", "see", "max", "teles"};
    static final int[] CFG_DEF = {24, 32, 48, 4, 4}, CFG_MIN = {4, 8, 16, 1, 1}, CFG_MAX = {30, 96, 128, 12, 8};
    static int[] cfg;
    static java.nio.file.Path fpsFile(MinecraftServer s) { return s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("network-tele.txt"); }
    static int cfg(MinecraftServer s, int k) {
        if (cfg == null) {
            cfg = CFG_DEF.clone();
            try {
                for (String line : java.nio.file.Files.readAllLines(fpsFile(s))) {
                    String[] kv = line.trim().split("=");
                    if (kv.length == 1 && !kv[0].isEmpty()) cfg[0] = Integer.parseInt(kv[0]);   // (the old file: only the pictures a second)
                    else for (int i = 0; i < CFG_KEY.length; i++) if (kv.length == 2 && kv[0].equals(CFG_KEY[i])) cfg[i] = Math.max(CFG_MIN[i], Math.min(CFG_MAX[i], Integer.parseInt(kv[1])));
                }
            } catch (Exception ignored) { }
        }
        return cfg[k];
    }
    static void setCfg(MinecraftServer s, int k, int v) {
        cfg(s, 0);
        cfg[k] = Math.max(CFG_MIN[k], Math.min(CFG_MAX[k], v));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < CFG_KEY.length; i++) b.append(CFG_KEY[i]).append('=').append(cfg[i]).append('\n');
        try { java.nio.file.Files.writeString(fpsFile(s), b); } catch (Exception ignored) { }
        if (k == 1) for (Live lv : LIVE.values()) { TvVoice.distance(lv.channel, cfg[1]); for (Object c : lv.mirrorCh) TvVoice.distance(c, cfg[1]); }   // (the ones on now hear it too)
    }
    static int fpsDef(MinecraftServer s) { return cfg(s, 0); }
    /** Every TV in the worlds now, to find a person's others. */
    static final java.util.Set<TvBlockEntity> TVS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    static int fps(int f) { int best = FPS[0]; for (int v : FPS) if (Math.abs(v - f) < Math.abs(best - f)) best = v; return best; }
    /** One at a time per person. */
    static final Map<UUID, Live> LIVE = new LinkedHashMap<>();

    /** The cinema (0.69): the live on its screen (the staff chooses it) and the voice its sound comes out of. */
    static UUID cine;
    static Object cineCh;
    static void cine(MinecraftServer s, UUID who) {
        cine = who; cineCh = null;
        Live v = who == null ? null : LIVE.get(who);
        ServerLevel city = s.getLevel(Plots.WORLD);
        if (v != null && v.audio && city != null) {
            try { cineCh = TvVoice.channel(city, new BlockPos(CityPlan.CINE_SOUND[0], CityPlan.CINE_SOUND[1], CityPlan.CINE_SOUND[2]), v.who, () -> v.self, 26); } catch (Throwable t) { cineCh = null; }
        }
        broadcast(s);
    }

    /** Touched: its owner gets its menu; anyone else, whose it is. */
    static void use(ServerPlayer p, BlockPos pos) {
        if (!(p.level().getBlockEntity(pos) instanceof TvBlockEntity be)) return;
        if (be.owner == null) { be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); be.setChanged(); }
        if (!p.getUUID().equals(be.owner)) {
            Live g = liveAt(p.level(), pos);
            if (g != null && g.game > 0) { join(p, g); return; }   // MODO JUEGO: you sit down to play
            Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Es la tele de " + be.ownerName + ".");
            return;
        }
        Live v = LIVE.get(p.getUUID());
        Net.send(p, "tvOpen", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "live", v != null && v.pos.equals(pos)));
    }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        BlockPos pos = new BlockPos(Net.i(o, "x", 0), Net.i(o, "y", 0), Net.i(o, "z", 0));
        switch (kind) {
            case "tvStart" -> { start(p, pos, o.has("a") && o.get("a").getAsBoolean(), Net.s(o, "t", "")); Live v = LIVE.get(p.getUUID()); if (v != null && Net.i(o, "g", 0) >= 2) { v.game = Math.min(4, Net.i(o, "g", 0)); priority(p.server); broadcast(p.server); } }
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
                setCfg(p.server, 0, fps(Net.i(o, "f", 24)));
                broadcast(p.server);
            }
            case "tvCfg" -> {   // staff: one of the settings
                if (!op(p)) return;
                int k = Net.i(o, "k", -1);
                if (k < 1 || k >= CFG_KEY.length) return;
                setCfg(p.server, k, Net.i(o, "v", CFG_DEF[k]));
                NetworkMod.LOG.info("[tele] {} puso {} en {}", p.getGameProfile().getName(), CFG_KEY[k], cfg[k]);
                broadcast(p.server);
            }
            case "tvWatch" -> {   // staff: its pictures to your notebook too, from anywhere (one at a time)
                for (Live v : LIVE.values()) v.watch.remove(p.getUUID());
                Live v = byName(Net.s(o, "who", ""));
                if (v != null && op(p)) v.watch.add(p.getUUID());
            }
            case "tvUnwatch" -> { for (Live v : LIVE.values()) v.watch.remove(p.getUUID()); }
            case "tvGame" -> {   // the one showing: MODO JUEGO, for how many (0 off)
                Live v = LIVE.get(p.getUUID());
                if (v == null) return;
                v.game = Net.i(o, "n", 0) >= 2 ? Math.min(4, Net.i(o, "n", 0)) : 0;
                for (int i = Math.max(1, v.game); i < 4; i++) leaveSeat(p.server, v, i);
                priority(p.server);
                broadcast(p.server);
            }
            case "tvCine" -> {   // staff: this one to the cinema (the one already there: out)
                if (!op(p)) return;
                Live v = byName(Net.s(o, "who", ""));
                UUID next = v == null || v.who.equals(cine) ? null : v.who;
                cine(p.server, next);
                NetworkMod.LOG.info("[tele] {} puso en el cine: {}", p.getGameProfile().getName(), next == null ? "nada" : v.name);
            }
            case "tvLeave" -> { for (Live v : LIVE.values()) for (int i = 1; i < 4; i++) if (p.getUUID().equals(v.seats[i])) { leaveSeat(p.server, v, i); broadcast(p.server); } }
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

    // ---------------------------------------------------------------- MODO JUEGO

    static Live liveAt(net.minecraft.world.level.Level l, BlockPos pos) { for (Live v : LIVE.values()) if (v.level == l && v.all().contains(pos)) return v; return null; }

    /** Someone near a TV in MODO JUEGO touches it: the first free seat is theirs. */
    static void join(ServerPlayer p, Live v) {
        for (int i = 1; i < v.game; i++) if (p.getUUID().equals(v.seats[i])) { Net.send(p, "tvSeat", Map.of("seat", i + 1, "x", v.pos.getX(), "y", v.pos.getY(), "z", v.pos.getZ())); return; }
        for (int i = 1; i < v.game; i++) if (v.seats[i] == null) {
            v.seats[i] = p.getUUID();
            Net.send(p, "tvSeat", Map.of("seat", i + 1, "x", v.pos.getX(), "y", v.pos.getY(), "z", v.pos.getZ()));
            ServerPlayer host = p.server.getPlayerList().getPlayer(v.who);
            if (host != null) Fx.toast(host, Fx.CYAN, "MODO JUEGO", p.getGameProfile().getName() + " es el jugador " + (i + 1) + ".");
            broadcast(p.server);
            return;
        }
        Fx.toast(p, Fx.CYAN, "MODO JUEGO", "Ya están los " + v.game + " jugadores: esperá que se libere un lugar.");
    }

    static void leaveSeat(MinecraftServer s, Live v, int i) {
        UUID u = v.seats[i];
        if (u == null) return;
        v.seats[i] = null;
        ServerPlayer host = s.getPlayerList().getPlayer(v.who);
        if (host != null) PacketDistributor.sendToPlayer(host, new NetworkMod.TvPad(v.pos.asLong(), i + 1, 0));   // (its buttons let go)
        ServerPlayer t = s.getPlayerList().getPlayer(u);
        if (t != null) Net.send(t, "tvUnseat", Map.of());
    }

    /** A seated player's buttons: on to the one showing (the seat is the server's, not what the player says). */
    static void pad(ServerPlayer p, NetworkMod.TvPad pd) {
        for (Live v : LIVE.values()) for (int i = 1; i < v.game; i++) if (p.getUUID().equals(v.seats[i])) {
            ServerPlayer host = p.server.getPlayerList().getPlayer(v.who);
            if (host != null) PacketDistributor.sendToPlayer(host, new NetworkMod.TvPad(v.pos.asLong(), i + 1, pd.bits()));
            return;
        }
    }

    /** While a game is on, it goes first: it at 30 pictures a second, the other TVs at 4 (their own back when no game is on). */
    static void priority(MinecraftServer s) {
        boolean any = false;
        for (Live v : LIVE.values()) any |= v.game > 0;
        for (Live v : LIVE.values()) {
            int want = v.game > 0 ? 30 : any ? 4 : v.fpsWas > 0 ? v.fpsWas : v.fps;
            if (v.game == 0 && any && v.fpsWas == 0) v.fpsWas = v.fps;
            if (!any) v.fpsWas = 0;
            if (want == v.fps) continue;
            v.fps = want;
            ServerPlayer sp = s.getPlayerList().getPlayer(v.who);
            if (sp != null) Net.send(sp, "tvFps", Map.of("f", v.fps));
        }
    }

    /** The staff, as the notebook shows them (an op, even one playing as a player). */
    static boolean op(ServerPlayer p) { return p.hasPermissions(2); }

    static Live byName(String who) { for (Live v : LIVE.values()) if (v.who.toString().equals(who)) return v; return null; }

    static void start(ServerPlayer p, BlockPos pos, boolean audio, String title) {
        if (!(p.level() instanceof ServerLevel l) || !(l.getBlockEntity(pos) instanceof TvBlockEntity be) || !p.getUUID().equals(be.owner)) return;
        if (p.distanceToSqr(Vec3.atCenterOf(pos)) > 12 * 12) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Acercate a tu tele para transmitir."); return; }
        stop(p.getUUID(), null);
        int max = cfg(p.server, 3);
        if (LIVE.size() >= max) { Fx.toast(p, Fx.CYAN, "TELEVISIÓN", "Ya hay " + max + (max == 1 ? " transmisión" : " transmisiones") + ": probá en un rato."); return; }
        Live v = new Live();
        v.level = l; v.pos = pos.immutable(); v.who = p.getUUID(); v.name = p.getGameProfile().getName(); v.last = v.since = System.currentTimeMillis();
        v.title = title.replaceAll("[\\p{Cntrl}§]", "").trim();
        if (v.title.length() > 40) v.title = v.title.substring(0, 40);
        v.fps = fpsDef(p.server);
        v.audio = audio && SVC;
        for (TvBlockEntity o : new ArrayList<>(TVS))   // your other TVs near it show it too
            if (o != be && !o.isRemoved() && o.getLevel() == l && p.getUUID().equals(o.owner) && o.getBlockPos().closerThan(pos, 64) && v.mirrors.size() < cfg(p.server, 4) - 1) v.mirrors.add(o.getBlockPos().immutable());
        if (v.audio) {
            try {
                v.channel = TvVoice.channel(l, v.pos, v.who, () -> v.self, cfg(p.server, 1));
                for (BlockPos m : v.mirrors) { Object c = TvVoice.channel(l, m, v.who, () -> v.self, cfg(p.server, 1)); if (c != null) v.mirrorCh.add(c); }
            } catch (Throwable t) { NetworkMod.LOG.warn("tele: sin audio ({})", t.toString()); }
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
        if (who.equals(cine)) { cine = null; cineCh = null; }   // (the cinema goes dark with it)
        for (int i = 1; i < 4; i++) leaveSeat(v.level.getServer(), v, i);
        if (v.game > 0) { v.game = 0; priority(v.level.getServer()); }
        ServerPlayer p = v.level.getServer().getPlayerList().getPlayer(who);
        if (p != null) Net.send(p, "tvEnd", Map.of("why", why == null ? "" : why));
        NetworkMod.LOG.info("[tele] {} dejó de transmitir", v.name);
        broadcast(v.level.getServer());
    }

    static void removed(Level level, BlockPos pos) {
        for (Live v : new ArrayList<>(LIVE.values())) {
            if (v.level != level) continue;
            if (v.pos.equals(pos)) stop(v.who, "Se sacó la tele.");
            else { int k = v.mirrors.indexOf(pos); if (k >= 0) { v.mirrors.remove(k); if (k < v.mirrorCh.size()) v.mirrorCh.remove(k); broadcast(level.getServer()); } }
        }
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
        if (f.frame() < 0) {   // the small copy, for the screens down the ways: to whoever is in the square or its ways
            ServerLevel city = p.server.getLevel(Plots.WORLD);
            if (city != null && f.data().length < 30000) for (ServerPlayer t : city.players()) if (t != p && CityPlan.inWays(t.getX(), t.getY(), t.getZ())) PacketDistributor.sendToPlayer(t, f);
            return;
        }
        double see = cfg(p.server, 2);
        java.util.Set<ServerPlayer> to = new java.util.HashSet<>();
        for (BlockPos b : v.all()) { Vec3 c = Vec3.atCenterOf(b); for (ServerPlayer t : v.level.players()) if (t != p && t.distanceToSqr(c) < see * see) to.add(t); }
        for (UUID u : v.watch) { ServerPlayer t = p.server.getPlayerList().getPlayer(u); if (t != null && t != p) to.add(t); }   // and the staff watching from their notebook (once each)
        if (v.who.equals(cine) && p.server.getLevel(Plots.WORLD) instanceof ServerLevel city)   // the cinema's: whole, to the ones inside
            for (ServerPlayer t : city.players()) if (t != p && CityPlan.in(CityPlan.CINE_BOX, t.getX(), t.getY(), t.getZ())) to.add(t);
        for (ServerPlayer t : to) PacketDistributor.sendToPlayer(t, f);
    }

    /** 20 ms of sound (Opus): into the voice chat, at the TV. */
    static void audio(ServerPlayer p, NetworkMod.TvAudio a) {
        Live v = LIVE.get(p.getUUID());
        if (v == null || !v.audio || v.channel == null || v.pos.asLong() != a.pos() || a.data().length > 1500) return;
        try { TvVoice.send(v.channel, a.data()); for (Object c : v.mirrorCh) TvVoice.send(c, a.data()); if (cineCh != null && v.who.equals(cine)) TvVoice.send(cineCh, a.data()); } catch (Throwable t) { v.audio = false; }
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
            double see = cfg(s, 2);
            for (ServerPlayer t : v.level.players()) if (!t.getUUID().equals(v.who) && t.distanceToSqr(c) < see * see) near++;
            int[] pr = Loot.get(s).of(v.who);
            Long home = pd.homes.get(v.who);
            Social.Clan cl = so.clanOf(v.who);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("x", v.pos.getX()); m.put("y", v.pos.getY()); m.put("z", v.pos.getZ()); m.put("n", v.name); m.put("u", v.who.toString()); m.put("a", v.audio);
            m.put("d", v.level.dimension().location().toString()); m.put("t", v.title); m.put("ago", (now - v.since) / 1000); m.put("near", near); m.put("f", v.fps);
            m.put("exp", pr[0]); m.put("dia", pr[3]); m.put("deaths", pr[4]); m.put("lots", pd.lotsOf(v.who)); m.put("size", pd.size(v.who)); m.put("lvl", home == null ? 0 : pd.lvl(home));
            m.put("clan", cl == null ? "" : cl.name);
            List<Object> mm = new ArrayList<>();
            for (BlockPos b : v.mirrors) mm.add(List.of(b.getX(), b.getY(), b.getZ()));
            m.put("m", mm);
            m.put("g", v.game);
            m.put("cine", v.who.equals(cine));
            List<Object> st = new ArrayList<>();
            for (int i = 1; i < Math.max(1, v.game); i++) { ServerPlayer sp = v.seats[i] == null ? null : s.getPlayerList().getPlayer(v.seats[i]); st.add(sp == null ? "" : sp.getGameProfile().getName()); }
            m.put("seats", st);
            l.add(m);
        }
        cfg(s, 0);
        Map<String, Object> out = Map.of("l", l, "fd", fpsDef(s), "cfg", cfg.clone());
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
            if (v.shot) continue;
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(v.who);
            if (p == null || p.level() != v.level) stop(v.who, "Te fuiste de donde está la tele.");
            else if (now - v.last > 8000) stop(v.who, "Se cortó la imagen.");
        }
    }

    @SubscribeEvent
    public static void out(PlayerEvent.PlayerLoggedOutEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        for (Live v : LIVE.values()) { v.watch.remove(p.getUUID()); for (int i = 1; i < 4; i++) if (p.getUUID().equals(v.seats[i])) leaveSeat(p.server, v, i); }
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
