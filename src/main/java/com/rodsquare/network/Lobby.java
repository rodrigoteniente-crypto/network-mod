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
    static final int VERSION = 14, OZ = StationPlan.OZ, FLOOR = StationPlan.FLOOR, TOP = FLOOR, PW = StationPlan.PW, PH = StationPlan.PH;
    static final int[][] PORTALS = StationPlan.PORTALS;
    static final int MUNDO = 0, PVP = 1, PARCELAS = 2;
    static final Block[] LINE = {Blocks.LIME_CONCRETE, Blocks.RED_CONCRETE, Blocks.YELLOW_CONCRETE};
    static final int TRACK_Z = StationPlan.TRACK_Z, X0 = StationPlan.X0, X1 = StationPlan.X1;
    static final ArrayDeque<Runnable> PENDING = new ArrayDeque<>();
    int built;

    static Lobby of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Lobby::new, (t, p) -> { Lobby d = new Lobby(); d.built = t.getInt("built"); return d; }, null), "network_lobby");
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("built", built); return t; }

    static void send(ServerPlayer p) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return;
        if (p.level() != l) Fx.travel(p);
        p.teleportTo(l, StationPlan.SPAWN_X, FLOOR + 1, StationPlan.SPAWN_Z, 180, 0);
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static void fill(ServerLevel l, int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(l, x, y, z, s);
    }
    static BlockState stair(Block blk, Direction f) { return blk.defaultBlockState().setValue(StairBlock.FACING, f); }

    // ---------------------------------------------------------------- build

    /** Builds StationPlan (the same data the offline preview renders), a slice of blocks per task. */
    static void build(ServerLevel l) {
        for (int cx = -4; cx <= 3; cx++) for (int cz = (3000 - 40) >> 4; cz <= (3000 + 40) >> 4; cz++) l.setChunkForced(cx, cz, false);  // previous lobby
        for (int cx = -10; cx <= 12; cx++) for (int cz = (OZ - 14) >> 4; cz <= (OZ + 14) >> 4; cz++) l.setChunkForced(cx, cz, true);
        var blocks = l.registryAccess().lookupOrThrow(Registries.BLOCK);
        java.util.Map<String, BlockState> cache = new java.util.HashMap<>();
        List<Runnable> batch = new ArrayList<>();
        StationPlan.build((x, y, z, st) -> {
            BlockState bs = cache.computeIfAbsent(st, k -> {
                try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(blocks, k, false).blockState(); }
                catch (Exception ex) { NetworkMod.LOG.error("bad block in plan: " + k); return b(Blocks.AIR); }
            });
            batch.add(() -> set(l, x, y, z, bs));
            if (batch.size() == 4000) { List<Runnable> run = new ArrayList<>(batch); PENDING.add(() -> run.forEach(Runnable::run)); batch.clear(); }
        });
        List<Runnable> run = new ArrayList<>(batch); PENDING.add(() -> run.forEach(Runnable::run));
    }

    // ---------------------------------------------------------------- train

    static final List<Display.BlockDisplay> TRAIN = new ArrayList<>();
    static final List<float[]> OFFSETS = new ArrayList<>();      // x, y, z offset and door slide direction (0 = fixed)
    static final int CAR = 13, CARS = 3, CYCLE = 1000;
    static final float STOP_X = -(CARS * (CAR + 1) - 1) / 2f, FAR_W = -130, FAR_E = 180;

    static ListTag floats(float... v) { ListTag t = new ListTag(); for (float f : v) t.add(FloatTag.valueOf(f)); return t; }

    static void part(ServerLevel l, BlockState st, float ox, float oy, float oz, float sx, float sy, float sz, float slide) {
        Display.BlockDisplay d = EntityType.BLOCK_DISPLAY.create(l);
        if (d == null) return;
        CompoundTag t = new CompoundTag();
        t.put("block_state", NbtUtils.writeBlockState(st));
        CompoundTag tr = new CompoundTag();
        tr.put("translation", floats(0, 0, 0)); tr.put("left_rotation", floats(0, 0, 0, 1)); tr.put("right_rotation", floats(0, 0, 0, 1)); tr.put("scale", floats(sx, sy, sz));
        t.put("transformation", tr);
        t.putInt("teleport_duration", 2);
        CompoundTag br = new CompoundTag(); br.putInt("sky", 15); br.putInt("block", 15); t.put("brightness", br);
        t.putFloat("view_range", 3f);
        d.load(t);
        d.addTag("network_train");
        d.setPos(FAR_W + ox, FLOOR - 1 + oy, TRACK_Z - 1.5 + oz);
        TRAIN.add(d);
        OFFSETS.add(new float[]{ox, oy, oz, slide});
        l.addFreshEntity(d);
    }

    /** Three cars, one stripe color each, sliding doors on the platform side. */
    static void spawnTrain(ServerLevel l) {
        for (int c = 0; c < CARS; c++) {
            float x = c * (CAR + 1);
            part(l, b(Blocks.BLACK_CONCRETE), x + 0.3f, 0, 0.3f, CAR - 0.6f, 0.45f, 2.4f, 0);
            part(l, b(Blocks.WHITE_CONCRETE), x, 0.45f, 0, CAR, 1.0f, 3, 0);
            part(l, b(LINE[c]), x - 0.01f, 1.45f, -0.01f, CAR + 0.02f, 0.3f, 3.02f, 0);
            part(l, b(Blocks.GRAY_STAINED_GLASS), x, 1.75f, 0, CAR, 1.05f, 3, 0);
            part(l, b(Blocks.WHITE_CONCRETE), x, 2.8f, 0, CAR, 0.5f, 3, 0);
            part(l, b(Blocks.LIGHT_GRAY_CONCRETE), x + 0.1f, 3.3f, 0.1f, CAR - 0.2f, 0.25f, 2.8f, 0);
            for (float dpos : new float[]{CAR * 0.3f, CAR * 0.7f}) {
                part(l, b(Blocks.LIGHT_GRAY_CONCRETE), x + dpos - 0.7f, 0.5f, -0.04f, 0.7f, 2.4f, 0.05f, -1);
                part(l, b(Blocks.LIGHT_GRAY_CONCRETE), x + dpos, 0.5f, -0.04f, 0.7f, 2.4f, 0.05f, 1);
            }
        }
        float front = CARS * (CAR + 1) - 1;
        part(l, b(Blocks.BLACK_CONCRETE), front, 1.75f, 0.2f, 0.06f, 1.05f, 2.6f, 0);
        part(l, b(Blocks.OCHRE_FROGLIGHT), front, 0.7f, 0.3f, 0.12f, 0.4f, 0.5f, 0);
        part(l, b(Blocks.OCHRE_FROGLIGHT), front, 0.7f, 2.2f, 0.12f, 0.4f, 0.5f, 0);
        part(l, b(Blocks.REDSTONE_BLOCK), -0.06f, 0.7f, 0.3f, 0.08f, 0.35f, 0.4f, 0);
        part(l, b(Blocks.REDSTONE_BLOCK), -0.06f, 0.7f, 2.3f, 0.08f, 0.35f, 0.4f, 0);
    }

    /** Arrive (ease out), stop with doors open, depart (ease in), then wait out of sight. */
    static void moveTrain(ServerLevel l, long tick) {
        int t = (int) (tick % CYCLE);
        float x, door = 0;
        if (t < 160) x = STOP_X + (FAR_W - STOP_X) * (float) Math.pow(1 - t / 160f, 2);
        else if (t < 340) { x = STOP_X; door = Math.min(1, Math.min((t - 175) / 12f, (325 - t) / 12f)); door = Math.max(0, door); }
        else if (t < 520) x = STOP_X + (FAR_E - STOP_X) * (float) Math.pow((t - 340) / 180f, 2);
        else x = FAR_W;
        if (t == 0) l.playSound(null, 0, FLOOR + 3, OZ + 6, net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value(), net.minecraft.sounds.SoundSource.AMBIENT, 2f, 1.2f);
        if (t == 175 || t == 313) l.playSound(null, 0, FLOOR + 2, OZ + 8, net.minecraft.sounds.SoundEvents.PISTON_EXTEND, net.minecraft.sounds.SoundSource.AMBIENT, 1f, 1.4f);
        if (t >= 520 && t != 520) return;   // parked: nothing to send
        for (int i = 0; i < TRAIN.size(); i++) {
            float[] o = OFFSETS.get(i);
            TRAIN.get(i).setPos(x + o[0] + o[3] * door * 0.7f, FLOOR - 1 + o[1], TRACK_Z - 1.5 + o[2]);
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
        for (int i = 0; i < 3; i++)
            if (Math.abs(p.getX() - PORTALS[i][0] - 0.5) <= PW + 0.5 && Math.abs(p.getZ() - PORTALS[i][1] - 0.5) <= 1.2 && p.getY() > FLOOR && p.getY() < FLOOR + PH) return i;
        return -1;
    }

    static void enter(ServerPlayer p, int route) {
        p.fallDistance = 0;
        p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        switch (route) {
            case MUNDO -> Plots.handle(p, NetworkMod.GO_WORLD, "");
            case PARCELAS -> Plots.handle(p, NetworkMod.GO_PLOT, "");
            default -> { Fx.err(p, "PVP", "Las arenas se están construyendo."); p.teleportTo(p.getX(), FLOOR + 1, PORTALS[PVP][1] + 3.5); }
        }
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
            && Plots.access(p, p.level(), b.getBlockPos()) != Plots.Access.NONE) Seats.sit(p, b.getBlockPos());
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) {
        ServerLevel l = e.getServer().getLevel(WORLD);
        if (l == null) return;
        Lobby d = of(l);
        if (d.built < VERSION) { build(l); d.built = VERSION; d.setDirty(); }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        for (int i = 0; i < 3 && !PENDING.isEmpty(); i++) PENDING.poll().run();
        MinecraftServer s = e.getServer();
        if (s.getLevel(WORLD) instanceof ServerLevel l) {
            if (s.getTickCount() % 2 == 0)
                for (ServerPlayer p : java.util.List.copyOf(l.players())) { int r = portalAt(p); if (r >= 0) enter(p, r); else if (p.getY() < FLOOR - 20) send(p); }
            if (PENDING.isEmpty() && !l.players().isEmpty()) {
                TRAIN.removeIf(Entity::isRemoved);
                if (TRAIN.isEmpty()) { OFFSETS.clear(); spawnTrain(l); }
                moveTrain(l, s.getTickCount());
            }
        }
        if (s.getTickCount() % 600 == 0) ranking(s);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { send(p); ranking(p.server); }
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getMainHandItem().isEmpty() && p.level().getBlockState(e.getPos()).getBlock() instanceof StairBlock
            && Plots.access(p, p.level(), e.getPos()) != Plots.Access.NONE && Seats.sit(p, e.getPos())) e.setCanceled(true);
    }
}
