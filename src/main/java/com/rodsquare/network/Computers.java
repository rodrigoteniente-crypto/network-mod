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
 * Terminals: one numbered computer per 640x640 region of EL POZO, at a position derived from the region
 * (so the server knows it before the chunk exists). They beep faster as you get close, become your
 * spawnpoints once found, and suck you back to NETWORK when you extract through them.
 */
public final class Computers extends SavedData {
    static final int REGION = 640;
    /** The start of EL POZO: five lifts, this far from the centre. */
    static final int STARTS = 5, START_R = 260;
    static int[] start(BlockPos sp, int i) { double a = i * Math.PI * 2 / STARTS + 1.3; return new int[]{sp.getX() + (int) Math.round(Math.cos(a) * START_R), sp.getZ() + (int) Math.round(Math.sin(a) * START_R)}; }

    /** Inside or right around a lift's shaft (a start or a terminal's): nobody breaks or puts anything there (only in creative). */
    static boolean shaft(ServerLevel l, BlockPos p) { return center(l, p, 3) != null; }

    /** The middle of the shaft whose column (within r) this is, or null. */
    static int[] center(ServerLevel l, BlockPos p, int r) {
        if (l.dimension() != Level.OVERWORLD) return null;
        BlockPos sp = l.getSharedSpawnPos();
        for (int i = 0; i < STARTS; i++) { int[] c = start(sp, i); if (Math.abs(p.getX() - c[0]) <= r && Math.abs(p.getZ() - c[1]) <= r) return c; }
        Pc pc = at(Math.floorDiv(p.getX(), REGION), Math.floorDiv(p.getZ(), REGION));
        return Math.abs(p.getX() - pc.x()) <= r && Math.abs(p.getZ() - pc.z() - 5) <= r ? new int[]{pc.x(), pc.z() + 5} : null;
    }

    /** Anyone down a shaft and not riding (the server restarted mid-ride, a lost packet): the lift takes them up from where they are. */
    static void stranded(MinecraftServer s) {
        ServerLevel ow = s.overworld();
        for (ServerPlayer p : ow.players()) {
            if (RISE.containsKey(p.getUUID()) || p.isSpectator()) continue;
            int[] c = center(ow, p.blockPosition(), 1);
            int top = c == null ? 0 : ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c[0] + 2, c[1]);   // the wall's top: the shaft's mouth
            BlockState wall = c == null ? null : ow.getBlockState(new BlockPos(c[0] + 2, p.getBlockY(), c[1]));
            boolean built = wall != null && (wall.is(Blocks.POLISHED_BLACKSTONE) || wall.is(Blocks.RED_CONCRETE) || wall.is(Blocks.BLACK_STAINED_GLASS));
            if (built && p.getY() < top - 2) {
                p.setNoGravity(true);
                RISE.put(p.getUUID(), top);
                RISE_B.put(p.getUUID(), new int[]{(int) Math.floor(p.getY()), c[0], c[1]});
                RISE_T.remove(p.getUUID());
                Net.send(p, "rise", Map.of("to", top));
            } else if (p.isNoGravity() && !SUCKING.containsKey(p.getUUID())) p.setNoGravity(false);
        }
    }

    static boolean guard(net.minecraft.world.entity.Entity e, net.minecraft.world.level.LevelAccessor l, BlockPos p) {
        if (!(l instanceof ServerLevel sl) || !shaft(sl, p) || e instanceof ServerPlayer sp && sp.isCreative()) return false;   // the admin too, unless in creative
        if (e instanceof ServerPlayer sp && sp.tickCount % 10 == 0) Fx.err(sp, "ASCENSOR", "El hueco del ascensor no se toca.");
        return true;
    }
    /** (0.74.2) A terminal outside, and the block it stands on: nobody breaks them (the owner in creative can). */
    static boolean terminal(net.minecraft.world.entity.Entity e, net.minecraft.world.level.LevelAccessor l, BlockPos p) {
        if (!(l instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD || e instanceof ServerPlayer sp && sp.isCreative()) return false;
        if (!l.getBlockState(p).is(NetworkMod.COMPUTER.get()) && !l.getBlockState(p.above()).is(NetworkMod.COMPUTER.get())) return false;
        if (e instanceof ServerPlayer sp) Fx.err(sp, "TERMINAL", "Las terminales no se rompen.");
        return true;
    }
    /** (0.75.1) Nor does a blast (a creeper beside it) take a terminal or what it stands on. */
    @SubscribeEvent public static void noBlast(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD) return;
        e.getAffectedBlocks().removeIf(b -> sl.getBlockState(b).is(NetworkMod.COMPUTER.get()) || sl.getBlockState(b.above()).is(NetworkMod.COMPUTER.get()));
    }
    @SubscribeEvent public static void noBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) { if (terminal(e.getPlayer(), e.getLevel(), e.getPos()) || guard(e.getPlayer(), e.getLevel(), e.getPos())) e.setCanceled(true); }
    @SubscribeEvent public static void noPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e) { if (guard(e.getEntity(), e.getLevel(), e.getPos())) e.setCanceled(true); }
    @SubscribeEvent public static void noPour(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (e.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem && guard(e.getEntity(), e.getLevel(), e.getPos().relative(e.getFace() == null ? Direction.UP : e.getFace()))) e.setCanceled(true);
    }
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
        var s = l.getServer();   // later, on a tick of its own: execute() runs it right away inside the chunk's loading, and its blocks then wait on chunks that wait on it (the server froze)
        s.tell(new net.minecraft.server.TickTask(s.getTickCount() + 1, () -> build(l, pc)));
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
        rising(s);
        if (now % 20 == 7) stranded(s);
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
            // (the signal meter and the beep towards the nearest terminal were taken out: asked)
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
            Fx.toast(p, Fx.BONE, "TERMINAL DESCUBIERTA", "TERMINAL #" + pc.num() + "|Quedó como spawnpoint. Al salir al exterior podés aparecer acá.");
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
        SUCKING.put(p.getUUID(), (long) p.server.getTickCount() + 64);
        Net.send(p, "liftDown", java.util.Map.of());   // back the way you came: down the lift
        Fx.sound(p, SoundEvents.PORTAL_TRIGGER, 0.5f, 1.8f);
    }

    static void favorite(ServerPlayer p, long k) {
        Computers d = get(p.server);
        if (!d.foundBy(p.getUUID()).contains(k)) return;
        d.fav.put(p.getUUID(), k);
        d.setDirty();
        Fx.toast(p, Fx.BONE, "SPAWNPOINT", "TERMINAL #" + byKey(k).num() + " aparece primera cuando salgas al exterior.");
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

    /** Chosen on the spawn list: from the lift it only sets where you will come out; the lift takes you. */
    static void go(ServerPlayer p, long k, boolean start) {
        if (!start && !get(p.server).foundBy(p.getUUID()).contains(k)) { Fx.err(p, "TERMINAL", "No descubriste esa terminal."); return; }
        if (Lobby.inCage(p) && !Lobby.DROP.containsKey(p.getUUID())) { Lobby.choose(p, k, start); return; }
        if (p.hasPermissions(2)) travel(p, k, start, true);
    }

    /** Into EL POZO at the start or at a terminal (`any`: even one you have not found, when you ride with someone). */
    static void travel(ServerPlayer p, long k, boolean start, boolean any) {
        if (!(p.level().dimension() == Lobby.WORLD || p.level().dimension() == Plots.WORLD)) return;   // only from NETWORK
        ServerLevel ow = p.server.overworld();
        Fx.travel(p);
        Lobby.DROP.remove(p.getUUID()); p.setNoGravity(false);
        if (start) {   // the start: one of five lifts in a ring around the centre, so not everybody comes up in the same place
            BlockPos sp = ow.getSharedSpawnPos();
            int[] c = start(sp, p.getRandom().nextInt(STARTS));
            rise(p, ow, c[0], c[1]);
            return;
        }
        if (!any && !get(p.server).foundBy(p.getUUID()).contains(k)) { Fx.err(p, "TERMINAL", "No descubriste esa terminal."); return; }
        Pc pc = byKey(k);
        build(ow, pc);
        rise(p, ow, pc.x(), pc.z() + 5);
    }

    /** Riding up: player -> the height where the shaft opens. */
    static final Map<java.util.UUID, Integer> RISE = new java.util.HashMap<>();
    static final java.util.Set<Long> SHAFTS = new java.util.HashSet<>();

    /** You come into EL POZO from the bottom of the world: a lit shaft goes from bedrock up to the surface
     *  (glass walls where it crosses water or caves) and the lift brings you up through it. */
    static void rise(ServerPlayer p, ServerLevel l, int cx, int cz) {
        int top = surface(l, cx, cz), bottom = -55;   // the lift's floor: Y -55
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) l.getChunk((cx + dx) >> 4, (cz + dz) >> 4);
        boolean fresh = SHAFTS.add(((long) cx << 32) | (cz & 0xFFFFFFFFL));
        for (int y = bottom - 1; y < top; y++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            if (!fresh && edge) continue;   // built before: the inside is emptied again (whatever fell or was poured in), the walls stay
            BlockPos bp = new BlockPos(cx + dx, y, cz + dz);
            BlockState was = l.getBlockState(bp), st;
            if (y == bottom - 1) st = Blocks.BLACK_CONCRETE.defaultBlockState();
            else if (edge) st = !was.getFluidState().isEmpty() || was.isAir() || !was.isSolid() ? Blocks.BLACK_STAINED_GLASS.defaultBlockState()
                : (y % 10 == 0 ? Blocks.RED_CONCRETE : Blocks.POLISHED_BLACKSTONE).defaultBlockState();
            else st = Math.abs(dx) == 1 && Math.abs(dz) == 1 && y % 8 == 0 ? Blocks.LIGHT.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (!edge && l.getBlockEntity(bp) != null) l.removeBlockEntity(bp);
            l.setBlock(bp, st, 2);
        }
        for (int y = top; y <= top + 3; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)   // nothing (a tree, a log) over the opening
            l.setBlock(new BlockPos(cx + dx, y, cz + dz), Blocks.AIR.defaultBlockState(), 2);
        if (fresh) for (int[] c : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) for (int y = top; y <= top + 2; y++)
            l.setBlock(new BlockPos(cx + c[0], y, cz + c[1]), Blocks.IRON_BARS.defaultBlockState(), 2);   // the lift's posts on the surface
        p.setNoGravity(true);
        p.teleportTo(l, cx + 0.5, bottom, cz + 0.5, p.getYRot(), 0);
        RISE.put(p.getUUID(), top);
        RISE_B.put(p.getUUID(), new int[]{bottom, cx, cz});
        RISE_T.remove(p.getUUID());
        Net.send(p, "rise", Map.of("to", top));
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PISTON_EXTEND, 0.8f, 0.5f);
    }

    static final Map<java.util.UUID, Integer> RISE_T = new java.util.HashMap<>();
    /** Where each ride started: {bottom, shaft x, shaft z}. */
    static final Map<java.util.UUID, int[]> RISE_B = new java.util.HashMap<>();
    static final double SPEED = 0.9;   // blocks a tick
    static void rising(MinecraftServer s) {
        RISE.entrySet().removeIf(en -> {
            ServerPlayer p = s.getPlayerList().getPlayer(en.getKey());
            if (p == null) { RISE_T.remove(en.getKey()); RISE_B.remove(en.getKey()); return true; }
            int top = en.getValue(), t = RISE_T.merge(en.getKey(), 1, Integer::sum);
            int[] b = RISE_B.getOrDefault(en.getKey(), new int[]{top, p.getBlockX(), p.getBlockZ()});
            p.fallDistance = 0;
            double want = Math.min(top, b[0] + t * SPEED);   // where the lift is now: the server says, not the player's game
            if (p.level() == s.overworld() && want < top - 0.05) {
                p.setDeltaMovement(0, SPEED, 0); p.hurtMarked = true;
                if (Math.abs(p.getY() - want) > 2.5 || Math.abs(p.getX() - b[1] - 0.5) > 1.6 || Math.abs(p.getZ() - b[2] - 0.5) > 1.6) p.teleportTo(b[1] + 0.5 + Math.max(-1.2, Math.min(1.2, p.getX() - b[1] - 0.5)), want, b[2] + 0.5 + Math.max(-1.2, Math.min(1.2, p.getZ() - b[2] - 0.5)));   // left behind (several riding, a slow connection): brought up to it
                return false;
            }
            RISE_T.remove(en.getKey()); RISE_B.remove(en.getKey());
            p.setNoGravity(false);
            Net.send(p, "riseEnd", Map.of());   // whatever happened, the ride is over: the player moves again
            if (p.level() != s.overworld()) return true;
            p.teleportTo(p.getX(), top, p.getZ());
            BlockPos c = new BlockPos(b[1], top, b[2]);
            boolean others = RISE.keySet().stream().anyMatch(o -> !o.equals(en.getKey()) && java.util.Arrays.equals(RISE_B.get(o) == null ? null : new int[]{RISE_B.get(o)[1], RISE_B.get(o)[2]}, new int[]{b[1], b[2]}));
            if (!others) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)   // the grate closes under your feet
                p.serverLevel().setBlock(new BlockPos(c.getX() + dx, top - 1, c.getZ() + dz), Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP), 3);
            Fx.sound(p, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE, 1f, 0.7f);
            return true;
        });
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

    /** For the admin's map (OP): every terminal anyone has found, and who found it. */
    static void syncAll(ServerPlayer p) {
        Computers d = get(p.server);
        Map<Long, List<String>> who = new HashMap<>();
        d.found.forEach((u, ks) -> {
            var gp = p.server.getProfileCache() == null ? null : p.server.getProfileCache().get(u).orElse(null);
            String n = gp == null ? u.toString().substring(0, 8) : gp.getName();
            for (long k : ks) who.computeIfAbsent(k, x -> new ArrayList<>()).add(n);
        });
        List<Map<String, Object>> list = new ArrayList<>();
        who.forEach((k, ns) -> { Pc pc = byKey(k); list.add(Map.of("key", k, "num", pc.num(), "x", pc.x(), "z", pc.z(), "who", String.join(", ", ns), "n", ns.size())); });
        Net.send(p, "pcsAll", list);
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
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        syncList(p);
        if (Lobby.inCage(p) || p.level().dimension() == Plots.WORLD && p.getY() < CityPlan.G - 2 && Lobby.overPozo(p.getX(), p.getZ())) {   // came back inside the lift (it could be leaving): on the square, beside it
            p.teleportTo(CityPlan.CX + 0.5, CityPlan.G + 1, CityPlan.CZ + CityPlan.POZO_R + 3.5);
            p.setNoGravity(false); p.fallDistance = 0;
        }
        if (p.level() == p.server.overworld() && p.level().getBlockState(BlockPos.containing(p.getEyePosition())).isSuffocating(p.level(), BlockPos.containing(p.getEyePosition()))) {   // the world under them changed: up to the open air
            p.teleportTo(p.getX(), surface(p.serverLevel(), p.getBlockX(), p.getBlockZ()) + 1, p.getZ());
            p.fallDistance = 0;
        }
        ServerLevel l = p.serverLevel();   // left at the bottom of a shaft (the server restarted mid-ride): up you go
        if (l == p.server.overworld() && p.getY() < l.getMinBuildHeight() + 8 && l.getChunkSource().getChunkNow(p.getBlockX() >> 4, p.getBlockZ() >> 4) != null && l.getBlockState(p.blockPosition().below()).is(Blocks.BLACK_CONCRETE) && l.getBlockState(p.blockPosition().above(3)).isAir()) {
            int y = p.getBlockY() + 3, max = l.getMaxBuildHeight() - 2;
            while (y < max && (l.getBlockState(new BlockPos(p.getBlockX(), y, p.getBlockZ())).isAir() || l.getBlockState(new BlockPos(p.getBlockX(), y, p.getBlockZ())).is(Blocks.LIGHT))) y++;
            if (y < max) p.teleportTo(p.getX(), y + 1, p.getZ());
            else { BlockPos sp = l.getSharedSpawnPos(); p.teleportTo(sp.getX() + 0.5, surface(l, sp.getX(), sp.getZ()) + 1, sp.getZ() + 0.5); }
            p.setNoGravity(false); p.fallDistance = 0;
        }
    }
}
