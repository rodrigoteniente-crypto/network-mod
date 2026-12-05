package com.rodsquare.network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import java.util.Comparator;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The lobby is an underground amethyst cavern city: a lantern-lit stone bridge over a lake,
 * forking to three glowing portals. Built once by code, in slices, far from the old station.
 * No floating text: places are named by the HUD (see ClientEvents#placeCard).
 */
/**
 * The lobby is a compact, bright subway station: you arrive on the platform, a train comes and goes,
 * and three colored floor lines lead to three gates: left MUNDO, middle PVP, right PARCELAS.
 * Built once by code from vanilla blocks; the train is a handful of block displays moved by the server.
 */
public final class Lobby extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "lobby"));
    static final int VERSION = 22, OZ = CityPlan.OZ, FLOOR = CityPlan.G, TOP = FLOOR;
    /** Entrance trigger centers; kept under this name for the HUD and menu. */
    static final int[][] PORTALS = CityPlan.DOORS;
    static final int MUNDO = 0, PVP = 1, PARCELAS = 2;   // MUNDO is EL POZO: the hole in the middle of the alley
    static final Block[] LINE = {Blocks.LIME_CONCRETE, Blocks.RED_CONCRETE, Blocks.YELLOW_CONCRETE};
    static final ArrayDeque<Runnable> PENDING = new ArrayDeque<>();
    int built, plotCity;

    static Lobby of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Lobby::new, (t, p) -> { Lobby d = new Lobby(); d.built = t.getInt("built"); d.plotCity = t.getInt("plotCity"); return d; }, null), "network_lobby");
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("built", built); t.putInt("plotCity", plotCity); return t; }

    static void send(ServerPlayer p) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return;
        if (p.level() != l) Fx.travel(p);
        p.teleportTo(l, CityPlan.SPAWN_X, FLOOR + 1, CityPlan.SPAWN_Z, 180, 0);
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static void fill(ServerLevel l, int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(l, x, y, z, s);
    }
    static BlockState stair(Block blk, Direction f) { return blk.defaultBlockState().setValue(StairBlock.FACING, f); }

    // ---------------------------------------------------------------- build

    /** Builds CityPlan (the same data the offline preview renders), a slice of blocks per task. */
    static void build(ServerLevel l) {
        for (int cx = -10; cx <= 12; cx++) for (int cz = (4000 - 32) >> 4; cz <= (4000 + 16) >> 4; cz++) l.setChunkForced(cx, cz, false);  // previous station
        for (int cx = -13; cx <= 12; cx++) for (int cz = (OZ - 16) >> 4; cz <= (OZ + 48) >> 4; cz++) l.setChunkForced(cx, cz, true);   // avenue (cars) + plaza
        for (int cx = -1; cx <= 0; cx++) for (int cz = (CityPlan.SHAFT_Z - 8) >> 4; cz <= (CityPlan.SHAFT_Z + 8) >> 4; cz++) l.setChunkForced(cx, cz, true);   // intro shaft
        // the old city goes first: every non-air block above the ground, chunk by chunk (empty sections are skipped)
        int lim = CityPlan.R * CityPlan.CELL + 8;
        for (int cx = (-lim) >> 4; cx <= lim >> 4; cx++) for (int cz = (OZ - lim) >> 4; cz <= (OZ + lim) >> 4; cz++) {
            int fcx = cx, fcz = cz;
            PENDING.add(() -> wipe(l, fcx, fcz));
        }
        var blocks = l.registryAccess().lookupOrThrow(Registries.BLOCK);
        java.util.Map<String, BlockState> cache = new java.util.HashMap<>();
        List<Runnable> batch = new ArrayList<>();
        CityPlan.build((x, y, z, st) -> {
            BlockState bs = cache.computeIfAbsent(st, k -> {
                try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(blocks, k, false).blockState(); }
                catch (Exception ex) { NetworkMod.LOG.error("bad block in plan: " + k); return b(Blocks.AIR); }
            });
            batch.add(() -> set(l, x, y, z, bs));
            if (batch.size() == 4000) { List<Runnable> run = new ArrayList<>(batch); PENDING.add(() -> run.forEach(Runnable::run)); batch.clear(); }
        });
        List<Runnable> run = new ArrayList<>(batch); PENDING.add(() -> run.forEach(Runnable::run));
    }

    /** Clears a chunk above the lobby floor (the shaft of the intro is far away and untouched). */
    static void wipe(ServerLevel l, int cx, int cz) {
        var chunk = l.getChunk(cx, cz);
        BlockState air = b(Blocks.AIR);
        var sections = chunk.getSections();
        for (int si = 0; si < sections.length; si++) {
            var sec = sections[si];
            if (sec == null || sec.hasOnlyAir()) continue;
            int baseY = l.getSectionYFromSectionIndex(si) << 4;
            for (int y = 0; y < 16; y++) {
                int wy = baseY + y;
                if (wy <= FLOOR) continue;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    if (sec.getBlockState(x, y, z).isAir()) continue;
                    l.setBlock(new BlockPos((cx << 4) + x, wy, (cz << 4) + z), air, 2 | 16);
                }
            }
        }
    }

    // ---------------------------------------------------------------- train

    static final List<Display.BlockDisplay> TRAIN = new ArrayList<>();   // every moving display (cars)
    static final List<float[]> OFFSETS = new ArrayList<>();                // per display: car index, x/y/z offset
    static final List<int[]> CARS = new ArrayList<>();                      // per car: lane (+1 east, -1 west), start offset
    static final int SPAN = 400;   // cars loop over x in [-200, 200]
    static final Block[] PAINT = {Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE};

    static ListTag floats(float... v) { ListTag t = new ListTag(); for (float f : v) t.add(FloatTag.valueOf(f)); return t; }

    static void part(ServerLevel l, int car, BlockState st, float ox, float oy, float oz, float sx, float sy, float sz) {
        Display.BlockDisplay d = EntityType.BLOCK_DISPLAY.create(l);
        if (d == null) return;
        CompoundTag t = new CompoundTag();
        t.put("block_state", NbtUtils.writeBlockState(st));
        CompoundTag tr = new CompoundTag();
        tr.put("translation", floats(0, 0, 0)); tr.put("left_rotation", floats(0, 0, 0, 1)); tr.put("right_rotation", floats(0, 0, 0, 1)); tr.put("scale", floats(sx, sy, sz));
        t.put("transformation", tr);
        t.putInt("teleport_duration", 2);
        CompoundTag br = new CompoundTag(); br.putInt("sky", 15); br.putInt("block", 15); t.put("brightness", br);
        t.putFloat("view_range", 4f);
        d.load(t);
        d.addTag("network_train");
        d.setPos(0, FLOOR + 1 + oy, OZ);
        TRAIN.add(d);
        OFFSETS.add(new float[]{car, ox, oy, oz});
        l.addFreshEntity(d);
    }

    /** Ten cars on the main avenue, five each way, lights at the right ends. */
    static void spawnTrain(ServerLevel l) {
        for (int i = 0; i < 10; i++) {
            int lane = i % 2 == 0 ? 1 : -1;
            CARS.add(new int[]{lane, i * 41});
            float front = lane > 0 ? 4.05f : -0.15f, back = lane > 0 ? -0.15f : 4.05f;
            part(l, i, b(PAINT[i % PAINT.length]), 0, 0.2f, 0, 4.0f, 1.0f, 2.0f);
            part(l, i, b(Blocks.BLACK_STAINED_GLASS), lane > 0 ? 0.9f : 0.7f, 1.2f, 0.1f, 2.4f, 0.75f, 1.8f);
            part(l, i, b(Blocks.OCHRE_FROGLIGHT), front, 0.45f, 0.2f, 0.1f, 0.35f, 0.4f);
            part(l, i, b(Blocks.OCHRE_FROGLIGHT), front, 0.45f, 1.4f, 0.1f, 0.35f, 0.4f);
            part(l, i, b(Blocks.REDSTONE_BLOCK), back, 0.5f, 0.2f, 0.1f, 0.3f, 0.4f);
            part(l, i, b(Blocks.REDSTONE_BLOCK), back, 0.5f, 1.4f, 0.1f, 0.3f, 0.4f);
        }
    }

    /** Constant speed, looping; each lane on its side of the yellow line. */
    static void moveTrain(ServerLevel l, long tick) {
        for (int i = 0; i < TRAIN.size(); i++) {
            float[] o = OFFSETS.get(i);
            int[] car = CARS.get((int) o[0]);
            float x = Math.floorMod(tick / 2 + car[1] * 2L, SPAN * 2) / 2f;          // 0.25 block/tick
            x = car[0] > 0 ? x - SPAN / 2f : SPAN / 2f - x;
            float z = OZ + (car[0] > 0 ? 3 : -5);
            Display.BlockDisplay d = TRAIN.get(i);
            float nx = x + o[1];
            if (Math.abs(nx - d.getX()) > 10) d.setPos(nx, FLOOR + 1 + o[2], z + o[3]);  // wrap: jump without interpolation
            else d.setPos(nx, FLOOR + 1 + o[2], z + o[3]);
        }
    }

    /** Stale train parts loaded from disk are dropped; the live train is respawned when someone is around. */
    @SubscribeEvent
    public static void onEntityJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getEntity().getTags().contains("network_train") && !TRAIN.contains(e.getEntity())) e.setCanceled(true);
    }

    // ---------------------------------------------------------------- runtime

    /** Standing inside a gate opening? */
    static int portalAt(ServerPlayer p) {
        for (int i = 0; i < 3; i++) {
            double dx = Math.abs(p.getX() - PORTALS[i][0] - 0.5), dz = Math.abs(p.getZ() - PORTALS[i][1] - 0.5);
            boolean in = switch (PORTALS[i][2]) {
                case 1 -> dx <= 2.0 && dz <= 2.4 && p.getY() > FLOOR && p.getY() < FLOOR + 6;   // side door recess
                case 2 -> dx <= 1.6 && dz <= 1.6 && p.getY() < FLOOR + 0.3;                       // dropped into the pozo
                default -> dx <= 2.5 && dz <= 1.5 && p.getY() > FLOOR && p.getY() < FLOOR + 6;
            };
            if (in) return i;
        }
        return -1;
    }

    static final java.util.Map<java.util.UUID, Long> COOLDOWN = new java.util.HashMap<>();

    static void enter(ServerPlayer p, int route) {
        long now = p.server.getTickCount();
        if (Computers.SUCKING.containsKey(p.getUUID())) return;
        if (COOLDOWN.getOrDefault(p.getUUID(), 0L) > now) return;
        COOLDOWN.put(p.getUUID(), now + (route == MUNDO ? 600 : 40));
        p.fallDistance = 0;
        p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        switch (route) {
            case MUNDO -> Plots.handle(p, NetworkMod.GO_WORLD, "");
            case PARCELAS -> Plots.handle(p, NetworkMod.GO_PLOT, "");
            default -> { Fx.err(p, "PVP", "Las arenas se están construyendo. Volvé pronto."); p.teleportTo((ServerLevel) p.level(), -2.5, FLOOR + 1, PORTALS[PVP][1] + 0.5, 90f, 0f); }
        }
    }

    static volatile boolean live;

    /** Asks Kick whether rodsquare is live (off-thread); tells everyone when it changes. Cloudflare may refuse: then we just say offline. */
    static void pollKick(MinecraftServer s) {
        var client = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(8)).build();
        var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create("https://kick.com/api/v2/channels/rodsquare"))
            .header("User-Agent", "Mozilla/5.0 NETWORK").header("Accept", "application/json").timeout(java.time.Duration.ofSeconds(10)).build();
        client.sendAsync(req, java.net.http.HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
            boolean on = err == null && res.statusCode() == 200 && res.body().contains("\"livestream\":{") ;
            s.execute(() -> { if (on != live) { live = on; PacketDistributor.sendToAllPlayers(new NetworkMod.Live(on)); } });
        });
    }

    /** Top deposited balances, sent to everyone for the RANKINGS menu. */
    static void ranking(MinecraftServer s) {
        String top = Plots.get(s).lots.values().stream().collect(Collectors.groupingBy(u -> u, Collectors.counting())).entrySet().stream()
            .sorted(Comparator.comparingLong(e -> -e.getValue())).limit(10)
            .map(e -> Plots.name(s, e.getKey()) + ":" + e.getValue()).collect(Collectors.joining(","));
        PacketDistributor.sendToAllPlayers(new NetworkMod.Ranking(top));
    }

    /** [E]: stairs are seats anywhere you're allowed. */
    static void interact(ServerPlayer p) {
        HitResult h = p.pick(5, 0, false);
        if (h instanceof BlockHitResult b && p.level().getBlockState(b.getBlockPos()).getBlock() instanceof StairBlock
            && Plots.access(p, p.level(), b.getBlockPos()) != Plots.Access.NONE) { Seats.sit(p, b.getBlockPos()); return; }
        if (h instanceof BlockHitResult b && p.level().getBlockState(b.getBlockPos()).getBlock() instanceof ComputerBlock) Computers.use(p, b.getBlockPos());
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) {
        ServerLevel l = e.getServer().getLevel(WORLD);
        if (l == null) return;
        Lobby d = of(l);
        if (d.built < VERSION) { build(l); d.built = VERSION; d.setDirty(); }
        ServerLevel pl = e.getServer().getLevel(Plots.WORLD);
        if (pl != null && d.plotCity < 1) { Plots.prefill(pl); d.plotCity = 1; d.setDirty(); }
        if (pl != null && d.plotCity < 2) { PlotTown.build(pl); d.plotCity = 3; d.setDirty(); }   // a new town is built small already
        if (pl != null && d.plotCity < 3) { PlotTown.refresh(pl); d.plotCity = 3; d.setDirty(); }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        for (int i = 0; i < 3 && !PENDING.isEmpty(); i++) {
            Runnable job = PENDING.poll();
            try { job.run(); } catch (Exception ex) { NetworkMod.LOG.error("build step failed, skipped", ex); }   // a bad build step must never take the server down
        }
        MinecraftServer s = e.getServer();
        if (s.getLevel(WORLD) instanceof ServerLevel l) {
            if (s.getTickCount() % 2 == 0)
                for (ServerPlayer p : java.util.List.copyOf(l.players())) { int r = portalAt(p); if (r >= 0) enter(p, r); else if (p.getY() < FLOOR - 20 && !FALLING.containsKey(p.getUUID())) send(p); }
            boolean cars = !"off".equals(Social.get(s).cfg.get("cars"));   // admin switch
            if (!cars && !TRAIN.isEmpty()) { TRAIN.forEach(Entity::discard); TRAIN.clear(); OFFSETS.clear(); CARS.clear(); }
            if (PENDING.isEmpty() && !l.players().isEmpty()) {
                TRAIN.removeIf(Entity::isRemoved);
                if (cars && TRAIN.isEmpty()) { OFFSETS.clear(); CARS.clear(); spawnTrain(l); }
                if (cars) moveTrain(l, s.getTickCount());
                if (s.getTickCount() % 20 == 0) {   // rooftop aviation lights blink together
                    boolean on = s.getTickCount() % 40 == 0;
                    BlockState lamp = b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, on);
                    for (int[] bp : CityPlan.BEACONS) { BlockPos pos = new BlockPos(bp[0], bp[1], bp[2]); if (l.isLoaded(pos)) l.setBlock(pos, lamp, 2); }
                }
            }
        }
        falling(s);
        if (s.getTickCount() % 600 == 0) ranking(s);
        if (s.getTickCount() % 1200 == 40) pollKick(s);
    }

    /** Joining: you fall slowly down the shaft while the logo fades in, then land in the city. */
    static final java.util.Map<java.util.UUID, Integer> FALLING = new java.util.HashMap<>();
    static void intro(ServerPlayer p) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null || !PENDING.isEmpty()) { send(p); return; }
        p.teleportTo(l, CityPlan.SHAFT_X + 0.5, CityPlan.SHAFT_TOP, CityPlan.SHAFT_Z + 0.5, 0, 90);
        FALLING.put(p.getUUID(), 0);
    }
    static void falling(MinecraftServer s) {
        FALLING.entrySet().removeIf(en -> {
            ServerPlayer p = s.getPlayerList().getPlayer(en.getKey());
            if (p == null || p.level().dimension() != WORLD) return true;
            int t = en.getValue() + 1;
            en.setValue(t);
            p.fallDistance = 0;
            p.setDeltaMovement(0, t < 20 ? -0.05 * t / 20 : -0.42, 0);   // ease into a steady, slow fall
            p.hurtMarked = true;
            if (p.getY() < CityPlan.SHAFT_BOTTOM + 6 || t > 400) { send(p); return true; }
            return false;
        });
    }

    /** Dying anywhere brings you back to the city. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) send(p);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { intro(p); ranking(p.server); PacketDistributor.sendToPlayer(p, new NetworkMod.Live(live)); }
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getMainHandItem().isEmpty() && p.level().getBlockState(e.getPos()).getBlock() instanceof StairBlock
            && Plots.access(p, p.level(), e.getPos()) != Plots.Access.NONE && Seats.sit(p, e.getPos())) e.setCanceled(true);
    }
}
