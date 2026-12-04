package com.rodsquare.network;

import java.util.ArrayDeque;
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
public final class Lobby extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "lobby"));
    static final int VERSION = 6, OZ = 1000, FLOOR = 66, WATER = 50, RX = 58, RY = 34, RZ = 58, CY = 70;
    /** Portal centers (x, z) relative to the cave; index = route. */
    static final int[][] PORTALS = {{-36, OZ - 18}, {0, OZ - 40}, {36, OZ - 18}};
    static final int MUNDO = 0, PARCELAS = 1, PVP = 2;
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
        p.teleportTo(l, 0.5, FLOOR + 1, OZ + 32.5, 180, 0);
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static boolean air(ServerLevel l, int x, int y, int z) { return l.getBlockState(new BlockPos(x, y, z)).isAir(); }

    // ---------------------------------------------------------------- build

    static void build(ServerLevel l) {
        // release the old station's force-loaded chunks
        for (int cx = -4; cx <= 3; cx++) for (int cz = -1; cz <= 0; cz++) l.setChunkForced(cx, cz, false);
        for (int cx = -3; cx <= 3; cx++) for (int cz = (OZ - 40) >> 4; cz <= (OZ + 40) >> 4; cz++) l.setChunkForced(cx, cz, true);
        SimplexNoise n = new SimplexNoise(RandomSource.create(1000));
        for (int x = -RX - 6; x <= RX + 6; x++) { int fx = x; PENDING.add(() -> shell(l, n, fx)); }
        PENDING.add(() -> ceiling(l));
        PENDING.add(() -> paths(l));
        for (int i = 0; i < 3; i++) { int fi = i; PENDING.add(() -> portal(l, fi)); }
        PENDING.add(() -> lights(l));
    }

    /** Distance-like value: < 1 inside the cave. Noise roughs up the walls. */
    static double cave(SimplexNoise n, int x, int y, int z) {
        double dx = x / (double) RX, dy = (y - CY) / (double) RY, dz = (z - OZ) / (double) RZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz) + n.getValue(x * 0.06, y * 0.06, z * 0.06) * 0.12;
    }

    static void shell(ServerLevel l, SimplexNoise n, int x) {
        BlockState[] rock = {b(Blocks.DEEPSLATE), b(Blocks.DEEPSLATE), b(Blocks.TUFF), b(Blocks.STONE), b(Blocks.CALCITE)};
        for (int z = OZ - RZ - 6; z <= OZ + RZ + 6; z++) for (int y = CY - RY - 6; y <= CY + RY + 6; y++) {
            double c = cave(n, x, y, z);
            if (c < 1) { if (y <= WATER) set(l, x, y, z, b(Blocks.WATER)); continue; }
            if (c > 1.14) continue;
            double v = n.getValue(x * 0.2, y * 0.2, z * 0.2);
            BlockState s = v > 0.55 ? b(Blocks.AMETHYST_BLOCK) : v < -0.6 ? b(Blocks.MOSS_BLOCK) : rock[Math.floorMod(x * 31 + y * 17 + z * 7, rock.length)];
            set(l, x, y, z, s);
        }
    }

    /** Dripstone, amethyst crystals and glowing lantern cubes hanging from the roof. */
    static void ceiling(ServerLevel l) {
        RandomSource r = RandomSource.create(7);
        for (int x = -RX; x <= RX; x += 3) for (int z = OZ - RZ; z <= OZ + RZ; z += 3) {
            int y = CY + RY + 4;
            while (y > CY && !air(l, x, y, z)) y--;
            if (y <= CY + 6) continue;
            int roll = r.nextInt(10);
            if (roll < 4) {
                int len = 1 + r.nextInt(4);
                for (int i = 0; i < len && air(l, x, y - i, z); i++)
                    set(l, x, y - i, z, b(Blocks.POINTED_DRIPSTONE).setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN)
                        .setValue(PointedDripstoneBlock.THICKNESS, i == len - 1 ? DripstoneThickness.TIP : i == len - 2 ? DripstoneThickness.FRUSTUM : DripstoneThickness.MIDDLE));
            } else if (roll < 6) {
                set(l, x, y, z, b(Blocks.AMETHYST_CLUSTER).setValue(AmethystClusterBlock.FACING, Direction.DOWN));
            } else if (roll < 7 && Math.floorMod(x + z, 6) == 0) {
                // chandelier: chain + a 2x2 cube of warm light wrapped in amethyst
                int drop = 3 + r.nextInt(6);
                for (int i = 0; i < drop; i++) set(l, x, y - i, z, b(Blocks.CHAIN));
                int cy = y - drop;
                for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) for (int dy = 0; dy < 2; dy++)
                    set(l, x + dx, cy - dy, z + dz, (dx + dy + dz) % 2 == 0 ? b(Blocks.OCHRE_FROGLIGHT) : b(Blocks.AMETHYST_BLOCK));
                set(l, x, cy - 2, z, b(Blocks.AMETHYST_CLUSTER).setValue(AmethystClusterBlock.FACING, Direction.DOWN));
            }
        }
    }

    static void bridge(ServerLevel l, int x0, int z0, int x1, int z1, int half) {
        BlockState[] floor = {b(Blocks.STONE_BRICKS), b(Blocks.STONE_BRICKS), b(Blocks.CRACKED_STONE_BRICKS), b(Blocks.MOSSY_STONE_BRICKS), b(Blocks.POLISHED_DEEPSLATE)};
        boolean alongZ = x0 == x1;
        int a = alongZ ? Math.min(z0, z1) : Math.min(x0, x1), e = alongZ ? Math.max(z0, z1) : Math.max(x0, x1);
        for (int t = a; t <= e; t++) for (int s = -half - 1; s <= half + 1; s++) {
            int x = alongZ ? x0 + s : t, z = alongZ ? t : z0 + s;
            boolean rail = Math.abs(s) == half + 1;
            set(l, x, FLOOR, z, floor[Math.floorMod(x * 13 + z * 7, floor.length)]);
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) if (!rail || y > FLOOR + 1) set(l, x, y, z, b(Blocks.AIR));
            if (rail) {
                set(l, x, FLOOR + 1, z, b(Blocks.STONE_BRICK_WALL));
                if (Math.floorMod(t, 4) == 0) { set(l, x, FLOOR + 2, z, b(Blocks.STONE_BRICK_WALL)); set(l, x, FLOOR + 3, z, b(Blocks.LANTERN)); }
            }
            // arches down to the lake every 8 blocks
            if (Math.floorMod(t, 8) == 0 && Math.abs(s) <= half) for (int y = FLOOR - 1; y > WATER - 4; y--) set(l, x, y, z, b(Blocks.STONE_BRICKS));
            else set(l, x, FLOOR - 1, z, b(Blocks.STONE_BRICK_SLAB).setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
        }
    }

    static void paths(ServerLevel l) {
        // spawn plaza: a round stone landing with a ring of lantern posts and benches facing the cave
        int pz = OZ + 32;
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > 10.4) continue;
            set(l, x, FLOOR, pz + z, d < 3 ? b(Blocks.CHISELED_STONE_BRICKS) : Math.floorMod((int) d, 3) == 0 ? b(Blocks.POLISHED_DEEPSLATE) : b(Blocks.STONE_BRICKS));
            for (int y = FLOOR + 1; y <= FLOOR + 5; y++) set(l, x, y, pz + z, b(Blocks.AIR));
            for (int y = FLOOR - 1; y > WATER - 4; y--) if (d < 9) set(l, x, y, pz + z, b(Blocks.STONE_BRICKS));
            if (d > 9.4 && Math.floorMod(x * 3 + z, 5) == 0) { set(l, x, FLOOR + 1, pz + z, b(Blocks.STONE_BRICK_WALL)); set(l, x, FLOOR + 2, pz + z, b(Blocks.LANTERN)); }
        }
        for (int dx = -6; dx <= 6; dx++) if (Math.abs(dx) > 2) set(l, dx, FLOOR + 1, pz + 7, b(Blocks.STONE_BRICK_STAIRS).setValue(StairBlock.FACING, Direction.SOUTH));
        bridge(l, 0, pz - 10, 0, OZ - 39, 2);            // main span north
        bridge(l, -35, OZ - 18, 0, OZ - 18, 2);         // west fork
        bridge(l, 0, OZ - 18, 35, OZ - 18, 2);          // east fork
    }

    /** A tall glowing gate; walking through it travels. */
    static void portal(ServerLevel l, int i) {
        int cx = PORTALS[i][0], cz = PORTALS[i][1];
        boolean alongX = i == PARCELAS;                 // north gate faces the bridge along z
        BlockState glass = i == MUNDO ? b(Blocks.WHITE_STAINED_GLASS) : i == PARCELAS ? b(Blocks.YELLOW_STAINED_GLASS) : b(Blocks.RED_STAINED_GLASS);
        for (int s = -4; s <= 4; s++) for (int y = FLOOR; y <= FLOOR + 10; y++) {
            int x = alongX ? cx + s : cx, z = alongX ? cz : cz + s;
            boolean frame = Math.abs(s) == 4 || y == FLOOR || y == FLOOR + 10;
            set(l, x, y, z, frame ? (y == FLOOR + 10 && Math.abs(s) % 2 == 0 ? b(Blocks.OCHRE_FROGLIGHT) : b(Blocks.POLISHED_DEEPSLATE)) : glass);
            // light behind the glass so the gate glows
            int bx = alongX ? x : x + (i == MUNDO ? -1 : 1), bz = alongX ? z - 1 : z;
            if (!frame) set(l, bx, y, bz, b(Blocks.LIGHT));
        }
        for (int s = -5; s <= 5; s++) for (int d = -2; d <= 2; d++) {
            int x = alongX ? cx + s : cx + d, z = alongX ? cz + d : cz + s;
            set(l, x, FLOOR - 1, z, b(Blocks.POLISHED_DEEPSLATE));
        }
        // glass becomes walkable "portal": clear it at foot level so players can step in
        for (int s = -3; s <= 3; s++) for (int y = FLOOR + 1; y <= FLOOR + 2; y++) {
            int x = alongX ? cx + s : cx, z = alongX ? cz : cz + s;
            set(l, x, y, z, b(Blocks.AIR));
        }
    }

    /** Invisible light blocks on a grid: the whole cave reads bright without visible fixtures. */
    static void lights(ServerLevel l) {
        for (int x = -RX; x <= RX; x += 7) for (int z = OZ - RZ; z <= OZ + RZ; z += 7) for (int y = WATER + 2; y <= CY + RY; y += 7)
            if (air(l, x, y, z)) set(l, x, y, z, b(Blocks.LIGHT));
    }

    // ---------------------------------------------------------------- runtime

    static int portalAt(ServerPlayer p) {
        for (int i = 0; i < 3; i++) {
            int cx = PORTALS[i][0], cz = PORTALS[i][1];
            AABB box = i == PARCELAS ? new AABB(cx - 3, FLOOR, cz - 0.6, cx + 4, FLOOR + 3, cz + 1.6) : new AABB(cx - 0.6, FLOOR, cz - 3, cx + 1.6, FLOOR + 3, cz + 4);
            if (box.contains(p.position())) return i;
        }
        return -1;
    }

    static void enter(ServerPlayer p, int route) {
        switch (route) {
            case MUNDO -> Plots.handle(p, NetworkMod.GO_WORLD, "");
            case PARCELAS -> Plots.handle(p, NetworkMod.GO_PLOT, "");
            default -> { Fx.err(p, "PVP", "Las arenas se están construyendo."); p.teleportTo(p.getX() - 4, FLOOR + 1, p.getZ()); }
        }
    }

    /** Top deposited balances, sent to everyone for the RANKINGS menu. */
    static void ranking(MinecraftServer s) {
        String top = Economy.get(s).balances.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue())).limit(10)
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
        if (s.getTickCount() % 5 == 0 && s.getLevel(WORLD) instanceof ServerLevel l)
            for (ServerPlayer p : java.util.List.copyOf(l.players())) { int r = portalAt(p); if (r >= 0) enter(p, r); }
        if (s.getTickCount() % 20 == 0 && s.getLevel(WORLD) instanceof ServerLevel l && !l.players().isEmpty())
            for (int[] pt : PORTALS) l.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, pt[0] + 0.5, FLOOR + 3, pt[1] + 0.5, 12, 1.2, 1.5, 1.2, 0.2);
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
