package com.rodsquare.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Terminals: one numbered computer per 320x320 region of EL POZO, at a position derived from the region
 * (so the server knows it before the chunk exists). They beep faster as you get close, become your
 * spawnpoints once found, and suck you back to NETWORK when you extract through them.
 */
public final class Computers extends SavedData {
    static final int REGION = 320;
    final Set<Long> placed = new HashSet<>();
    /** Height of each built terminal's block (older ones are found by scanning their column once). */
    final Map<Long, Integer> ys = new HashMap<>();

    // ------------------------------------------------------------------ on / off: 3 minutes on, 5 off, each on its own clock
    static final int PERIOD = 480, ON = 180;

    static long sec(MinecraftServer s) { return s.overworld().getGameTime() / 20; }
    static int phase(long key, long sec) { return (int) Math.floorMod(sec + Math.floorMod((key * 0x9E3779B97F4A7C15L) >>> 33, (long) PERIOD), (long) PERIOD); }
    static boolean on(long key, long sec) { return phase(key, sec) < ON; }
    /** Seconds until it switches (off if on, on if off). */
    static int left(long key, long sec) { int ph = phase(key, sec); return ph < ON ? ON - ph : PERIOD - ph; }
    static String mmss(int s) { return s / 60 + ":" + String.format("%02d", s % 60); }

    /** The terminal block, if its chunk is loaded. */
    BlockPos blockOf(ServerLevel l, Pc pc) {
        if (!placed.contains(pc.key()) || !l.hasChunk(pc.x() >> 4, pc.z() >> 4)) return null;
        Integer y = ys.get(pc.key());
        if (y == null) {
            int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pc.x(), pc.z());
            for (int yy = top + 2; yy > top - 10 && y == null; yy--) if (l.getBlockState(new BlockPos(pc.x(), yy, pc.z())).getBlock() instanceof ComputerBlock) y = yy;
            if (y == null) return null;
            ys.put(pc.key(), y);
            setDirty();
        }
        return new BlockPos(pc.x(), y, pc.z());
    }
    final Map<UUID, Set<Long>> found = new HashMap<>();
    final Map<UUID, Long> fav = new HashMap<>();

    static final Map<UUID, Long> NEXT_BEEP = new HashMap<>(), LAST_USED = new HashMap<>();
    static final Map<UUID, Long> SUCKING = new HashMap<>();

    record Pc(long key, int num, int x, int z) {}

    static Computers get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Computers::new, (t, p) -> {
            Computers d = new Computers();
            for (long k : t.getLongArray("placed")) d.placed.add(k);
            CompoundTag ys = t.getCompound("ys");
            for (String k : ys.getAllKeys()) d.ys.put(Long.parseLong(k), ys.getInt(k));
            CompoundTag f = t.getCompound("found"), v = t.getCompound("fav");
            for (String u : f.getAllKeys()) { Set<Long> s2 = new HashSet<>(); for (long k : f.getLongArray(u)) s2.add(k); d.found.put(UUID.fromString(u), s2); }
            for (String u : v.getAllKeys()) d.fav.put(UUID.fromString(u), v.getLong(u));
            return d;
        }, null), "network_computers");
    }

    @Override
    public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
        t.putLongArray("placed", placed.stream().mapToLong(Long::longValue).toArray());
        CompoundTag yt = new CompoundTag();
        ys.forEach((k, v) -> yt.putInt(Long.toString(k), v));
        t.put("ys", yt);
        CompoundTag f = new CompoundTag(), v = new CompoundTag();
        found.forEach((u, s) -> f.put(u.toString(), new LongArrayTag(s.stream().mapToLong(Long::longValue).toArray())));
        fav.forEach((u, k) -> v.putLong(u.toString(), k));
        t.put("found", f); t.put("fav", v);
        return t;
    }

    static long key(int rx, int rz) { return ((long) rx << 32) | (rz & 0xFFFFFFFFL); }

    static Pc at(int rx, int rz) {
        int h = CityPlan.hash(rx, 77, rz), h2 = CityPlan.hash(rz, 13, rx);
        return new Pc(key(rx, rz), 1000 + Math.floorMod(CityPlan.hash(rx, 91, rz), 9000),
            rx * REGION + 40 + Math.floorMod(h, REGION - 80), rz * REGION + 40 + Math.floorMod(h2, REGION - 80));
    }

    static Pc byKey(long k) { return at((int) (k >> 32), (int) k); }

    /** The computer nearest to (x, z) among the surrounding regions. */
    static Pc nearest(double x, double z, Set<Long> skip) {
        int rx = Math.floorDiv((int) x, REGION), rz = Math.floorDiv((int) z, REGION);
        Pc best = null;
        double bd = Double.MAX_VALUE;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            Pc pc = at(rx + i, rz + j);
            if (skip != null && skip.contains(pc.key())) continue;
            double d = (pc.x() - x) * (pc.x() - x) + (pc.z() - z) * (pc.z() - z);
            if (d < bd) { bd = d; best = pc; }
        }
        return best;
    }

    Set<Long> foundBy(UUID u) { return found.computeIfAbsent(u, k -> new HashSet<>()); }

    // ------------------------------------------------------------------ placement

    /** When the chunk holding a region's computer loads (new or old), build the little terminal there once. */
    @SubscribeEvent
    public static void chunk(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        ChunkPos cp = e.getChunk().getPos();
        Pc pc = at(Math.floorDiv(cp.getMinBlockX(), REGION), Math.floorDiv(cp.getMinBlockZ(), REGION));
        if (pc.x() >> 4 != cp.x || pc.z() >> 4 != cp.z) return;
        l.getServer().execute(() -> build(l, pc));
    }

    static void build(ServerLevel l, Pc pc) {
        Computers d = get(l.getServer());
        if (d.placed.contains(pc.key())) return;
        l.getChunk(pc.x() >> 4, pc.z() >> 4);   // loaded (or generated) first: an unloaded chunk reports the bottom of the world
        d.placed.add(pc.key());
        d.setDirty();
        int x = pc.x(), z = pc.z(), y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            l.setBlock(new BlockPos(x + dx, y - 1, z + dz), Math.abs(dx) == 2 || Math.abs(dz) == 2 ? Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState() : floor, 3);
            for (int dy = 0; dy <= 3; dy++) l.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 3);
        }
        Direction face = Direction.from2DDataValue(Math.floorMod(CityPlan.hash(x, 3, z), 4));
        l.setBlock(new BlockPos(x, y, z), Blocks.POLISHED_BLACKSTONE.defaultBlockState(), 3);
        l.setBlock(new BlockPos(x, y + 1, z), NetworkMod.COMPUTER.get().defaultBlockState().setValue(ComputerBlock.FACING, face)
            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, on(pc.key(), sec(l.getServer()))), 3);
        d.ys.put(pc.key(), y + 1);
        l.setBlock(new BlockPos(x + 1, y, z + 1), Blocks.LANTERN.defaultBlockState(), 3);
        l.setBlock(new BlockPos(x - 2, y, z - 2), Blocks.DEEPSLATE_TILE_WALL.defaultBlockState(), 3);
        l.setBlock(new BlockPos(x - 2, y + 1, z - 2), Blocks.DEEPSLATE_TILE_WALL.defaultBlockState(), 3);
        l.setBlock(new BlockPos(x + 2, y, z - 2), Blocks.DEEPSLATE_TILE_WALL.defaultBlockState(), 3);
    }

    static int surface(ServerLevel l, int x, int z) {
        l.getChunk(x >> 4, z >> 4);   // generate if needed
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    // ------------------------------------------------------------------ beeps + extraction countdown

    static final Map<java.util.UUID, Float> SIGNAL = new java.util.HashMap<>();

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        long now = s.getTickCount();
        SUCKING.entrySet().removeIf(en -> {
            ServerPlayer p = s.getPlayerList().getPlayer(en.getKey());
            if (p == null) return true;
            if (now < en.getValue()) return false;
            Net.send(p, "back", java.util.Map.of());
            Plots.arrive(p, true);   // home if you have one: that's where you GUARDÁS what you brought
            return true;
        });
        if (now % 2 != 0) return;
        Computers d = get(s);
        long sec = sec(s);
        if (now % 20 == 0) switches(s, d, sec);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.level().dimension() != Level.OVERWORLD || SUCKING.containsKey(p.getUUID())) continue;
            if (now % 100 == 0) near(p, d, sec);
            Pc pc = nearestOn(p.getX(), p.getZ(), sec);   // the beep leads to the closest terminal that is on
            double dist = pc == null ? 999 : Math.sqrt((pc.x() + 0.5 - p.getX()) * (pc.x() + 0.5 - p.getX()) + (pc.z() + 0.5 - p.getZ()) * (pc.z() + 0.5 - p.getZ()));
            if (now % 20 == 0) {   // signal strength for the HUD meter (0 when out of range, sent once)
                float sig = dist > 110 ? 0 : (float) (1 - dist / 110);
                Float last = SIGNAL.get(p.getUUID());
                if (sig > 0 || last != null && last > 0) Net.send(p, "sig", java.util.Map.of("s", sig));
                SIGNAL.put(p.getUUID(), sig);
            }
            if (pc == null || dist > 110) continue;
            long next = NEXT_BEEP.getOrDefault(p.getUUID(), 0L);
            if (now < next) continue;
            NEXT_BEEP.put(p.getUUID(), now + Math.max(4, (long) (dist / 2.2)));
            // the beep comes from the computer's direction, a few blocks away, faster and higher as you close in
            Vec3 dir = new Vec3(pc.x() + 0.5 - p.getX(), 0, pc.z() + 0.5 - p.getZ()).normalize().scale(Math.min(dist, 6));
            float pitch = (float) (0.7 + (1 - dist / 110) * 1.3);
            p.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_BIT, SoundSource.BLOCKS, p.getX() + dir.x, p.getEyeY(), p.getZ() + dir.z, 0.9f, pitch, p.getRandom().nextLong()));
        }
    }

    /** Terminals around a point (3x3 regions). */
    static List<Pc> around(double x, double z) {
        List<Pc> out = new ArrayList<>();
        int rx = Math.floorDiv((int) Math.floor(x), REGION), rz = Math.floorDiv((int) Math.floor(z), REGION);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) out.add(at(rx + i, rz + j));
        return out;
    }

    static Pc nearestOn(double x, double z, long sec) {
        Pc best = null;
        double bd = Double.MAX_VALUE;
        for (Pc pc : around(x, z)) {
            if (!on(pc.key(), sec)) continue;
            double dd = (pc.x() - x) * (pc.x() - x) + (pc.z() - z) * (pc.z() - z);
            if (dd < bd) { bd = dd; best = pc; }
        }
        return best;
    }

    /** Every second: terminals near players light up or go dark with their clock. */
    static void switches(MinecraftServer s, Computers d, long sec) {
        ServerLevel ow = s.overworld();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (ServerPlayer p : ow.players()) for (Pc pc : around(p.getX(), p.getZ())) {
            if (!seen.add(pc.key())) continue;
            BlockPos pos = d.blockOf(ow, pc);
            if (pos == null) continue;
            var st = ow.getBlockState(pos);
            if (!(st.getBlock() instanceof ComputerBlock)) continue;
            boolean on = on(pc.key(), sec);
            if (st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) == on) continue;
            ow.setBlock(pos, st.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, on), 3);
            ow.playSound(null, pos, on ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.2f, on ? 1.4f : 0.8f);
        }
    }

    /** Every 5 s: the terminals around you for the map, on or off, with their countdown. */
    static void near(ServerPlayer p, Computers d, long sec) {
        Set<Long> found = d.foundBy(p.getUUID());
        List<Map<String, Object>> list = new ArrayList<>();
        for (Pc pc : around(p.getX(), p.getZ())) {
            if (Math.hypot(pc.x() - p.getX(), pc.z() - p.getZ()) > 480) continue;
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("key", pc.key()); m.put("x", pc.x()); m.put("z", pc.z()); m.put("num", found.contains(pc.key()) ? pc.num() : 0);
            m.put("on", on(pc.key(), sec)); m.put("left", left(pc.key(), sec));
            list.add(m);
        }
        Net.send(p, "pcsNear", list);
    }

    // ------------------------------------------------------------------ actions

    /** Right-click on a terminal: discover it (spawnpoint), then open its screen. */
    static void use(ServerPlayer p, BlockPos pos) {
        Pc pc = at(Math.floorDiv(pos.getX(), REGION), Math.floorDiv(pos.getZ(), REGION));
        if (pc.x() != pos.getX() || pc.z() != pos.getZ()) { Fx.err(p, "TERMINAL", "Esta terminal no está conectada a la red."); return; }
        Computers d = get(p.server);
        boolean fresh = d.foundBy(p.getUUID()).add(pc.key());
        if (fresh) {
            d.setDirty();
            Fx.toast(p, Fx.BONE, "TERMINAL DESCUBIERTA", "TERMINAL #" + pc.num() + "|Quedó como spawnpoint. Al entrar al pozo podés aparecer acá.");
            Fx.sound(p, SoundEvents.BEACON_POWER_SELECT, 0.8f, 1.6f);
            syncList(p);
        }
        LAST_USED.put(p.getUUID(), pc.key());
        long sec = sec(p.server);
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("key", pc.key()); m.put("num", pc.num()); m.put("x", pos.getX()); m.put("y", pos.getY()); m.put("z", pos.getZ());
        m.put("fresh", fresh); m.put("fav", pc.key() == d.fav.getOrDefault(p.getUUID(), 0L)); m.put("found", d.foundBy(p.getUUID()).size());
        m.put("on", on(pc.key(), sec)); m.put("left", left(pc.key(), sec));
        Net.send(p, "pc", m);
    }

    /** Extract: you get pulled into the screen, then you're back in the city with your (still at-risk) haul. */
    static void extract(ServerPlayer p) {
        Long k = LAST_USED.get(p.getUUID());
        if (k == null) return;
        Pc pc = byKey(k);
        if (p.distanceToSqr(pc.x() + 0.5, p.getY(), pc.z() + 0.5) > 64) { Fx.err(p, "TERMINAL", "Alejaste demasiado de la terminal."); return; }
        long sec = sec(p.server);
        if (!on(k, sec)) { Fx.err(p, "TERMINAL APAGADA", "Se prende en " + mmss(left(k, sec)) + ". Buscá otra prendida en el mapa."); return; }
        SUCKING.put(p.getUUID(), (long) p.server.getTickCount() + 34);
        Net.send(p, "suck", java.util.Map.of("x", pc.x() + 0.5, "z", pc.z() + 0.5, "y", p.getEyeY()));
        Fx.sound(p, SoundEvents.PORTAL_TRIGGER, 0.5f, 1.8f);
    }

    static void favorite(ServerPlayer p, long k) {
        Computers d = get(p.server);
        if (!d.foundBy(p.getUUID()).contains(k)) return;
        d.fav.put(p.getUUID(), k);
        d.setDirty();
        Fx.toast(p, Fx.BONE, "SPAWNPOINT", "TERMINAL #" + byKey(k).num() + " aparece primera cuando entres al pozo.");
        syncList(p);
    }

    /** Entering EL POZO: offer every way in that you've earned. */
    static void offerSpawns(ServerPlayer p) {
        Computers d = get(p.server);
        ServerLevel ow = p.server.overworld();
        BlockPos sp = ow.getSharedSpawnPos();
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(Map.of("key", 0L, "num", 0, "x", sp.getX(), "z", sp.getZ(), "start", true));   // the start of the pozo: flagged, terminal keys can be 0 too
        long fav = d.fav.getOrDefault(p.getUUID(), 0L);
        List<Pc> mine = new ArrayList<>();
        for (long k : d.foundBy(p.getUUID())) mine.add(byKey(k));
        mine.sort((a, b) -> a.key() == fav ? -1 : b.key() == fav ? 1 : Integer.compare(a.num(), b.num()));
        for (Pc pc : mine) list.add(Map.of("key", pc.key(), "num", pc.num(), "x", pc.x(), "z", pc.z(), "fav", pc.key() == fav));
        Net.send(p, "spawns", list);
    }

    static void go(ServerPlayer p, long k, boolean start) {
        if (!(p.level().dimension() == Lobby.WORLD || p.level().dimension() == Plots.WORLD)) return;   // only from NETWORK
        ServerLevel ow = p.server.overworld();
        Fx.travel(p);
        Lobby.DROP.remove(p.getUUID()); p.setNoGravity(false);
        if (start) {
            BlockPos sp = ow.getSharedSpawnPos();
            p.teleportTo(ow, sp.getX() + 0.5, surface(ow, sp.getX(), sp.getZ()), sp.getZ() + 0.5, p.getYRot(), 0);
            return;
        }
        if (!get(p.server).foundBy(p.getUUID()).contains(k)) { Fx.err(p, "TERMINAL", "No descubriste esa terminal."); return; }
        Pc pc = byKey(k);
        build(ow, pc);
        int y = surface(ow, pc.x(), pc.z() + 2);
        p.teleportTo(ow, pc.x() + 0.5, y, pc.z() + 2.5, 180, 0);
    }

    /** Closed the spawn list without choosing: back up on the square, next to the pozo. */
    static void cancel(ServerPlayer p) {
        if (p.level().dimension() == Plots.WORLD && p.getY() < CityPlan.G + 0.5 && Lobby.overPozo(p.getX(), p.getZ())) {
            Fx.travel(p);
            p.teleportTo(CityPlan.CX + 0.5, CityPlan.G + 1, CityPlan.CZ + CityPlan.POZO_R + 3.5);
            p.fallDistance = 0;
        }
        Lobby.DROP.remove(p.getUUID()); p.setNoGravity(false);
    }

    static void syncList(ServerPlayer p) {
        List<Map<String, Object>> list = new ArrayList<>();
        Computers d = get(p.server);
        long fav = d.fav.getOrDefault(p.getUUID(), 0L);
        for (long k : d.foundBy(p.getUUID())) { Pc pc = byKey(k); list.add(Map.of("key", k, "num", pc.num(), "x", pc.x(), "z", pc.z(), "fav", k == fav)); }
        Net.send(p, "pcs", list);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) syncList(p);
    }
}
