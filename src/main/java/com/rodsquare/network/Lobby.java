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
    static final int VERSION = 7, OZ = 2000, FLOOR = 66, WATER = 56, TOP = 140, Z0 = OZ - 70, Z1 = OZ + 70;
    /** Portal centers (x, z); index = route. MUNDO/PVP sit in the side walls, PARCELAS at the north end. */
    static final int[][] PORTALS = {{-15, OZ - 15}, {0, Z0 + 9}, {15, OZ - 15}};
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
        p.teleportTo(l, 0.5, FLOOR + 1, Z1 - 4.5, 180, 0);
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static boolean air(ServerLevel l, int x, int y, int z) { return l.getBlockState(new BlockPos(x, y, z)).isAir(); }

    // ---------------------------------------------------------------- build

    static void build(ServerLevel l) {
        for (int cx = -4; cx <= 3; cx++) for (int cz = -1; cz <= 0; cz++) l.setChunkForced(cx, cz, false);   // old station
        for (int cx = -4; cx <= 3; cx++) for (int cz = (1000 - 64) >> 4; cz <= (1000 + 64) >> 4; cz++) l.setChunkForced(cx, cz, false); // old cave
        for (int cx = -4; cx <= 3; cx++) for (int cz = (Z0 - 8) >> 4; cz <= (Z1 + 8) >> 4; cz++) l.setChunkForced(cx, cz, true);
        SimplexNoise n = new SimplexNoise(RandomSource.create(2000));
        for (int z = Z0 - 6; z <= Z1 + 6; z++) { int fz = z; PENDING.add(() -> slice(l, n, fz)); }
        PENDING.add(() -> terraces(l));
        PENDING.add(() -> houses(l, n));
        PENDING.add(() -> bridges(l));
        PENDING.add(() -> greenery(l));
        PENDING.add(() -> lights(l));
        for (int i = 0; i < 3; i++) { int fi = i; PENDING.add(() -> portal(l, fi)); }
    }

    /** Inner face of the left (<0) / right (>0) canyon wall at height y: the gorge widens toward the sky. */
    static int face(SimplexNoise n, int side, int y, int z) {
        if (y <= FLOOR) return side * 8;
        return side * (16 + (y - FLOOR) / 4 + (int) Math.round(n.getValue(side * 50 + z * 0.05, y * 0.08) * 3));
    }

    static BlockState rock(SimplexNoise n, int x, int y, int z) {
        // horizontal strata, broad patches: reads as cliff, not noise
        int band = Math.floorMod((int) Math.floor((y + n.getValue(x * 0.03, z * 0.03) * 3) / 6), 4);
        double patch = n.getValue(x * 0.08, y * 0.08, z * 0.08);
        if (patch > 0.62) return b(Blocks.MOSSY_STONE_BRICKS);
        return switch (band) { case 0 -> b(Blocks.DEEPSLATE); case 1 -> b(Blocks.STONE); case 2 -> b(Blocks.COBBLED_DEEPSLATE); default -> b(Blocks.ANDESITE); };
    }

    static void slice(ServerLevel l, SimplexNoise n, int z) {
        boolean cap = z < Z0 || z > Z1;
        for (int y = 44; y <= TOP; y++) {
            int fl = face(n, -1, y, z), fr = face(n, 1, y, z);
            for (int x = -64; x <= 64; x++) {
                boolean solid = cap || x <= fl || x >= fr || y < 48;
                if (solid && (x < fl - 8 || x > fr + 8) && !cap) continue;     // shell thickness 8
                if (solid) set(l, x, y, z, y == TOP ? b(Blocks.GRASS_BLOCK) : rock(n, x, y, z));
                else set(l, x, y, z, y <= WATER ? b(Blocks.WATER) : b(Blocks.AIR));
            }
        }
        // cliff tops get grass so trees and the rim read green against the sky
        for (int x = -64; x <= 64; x++) if (!air(l, x, TOP, z) && air(l, x, TOP + 1, z)) set(l, x, TOP, z, b(Blocks.GRASS_BLOCK));
    }

    static void post(ServerLevel l, int x, int z) { set(l, x, FLOOR + 1, z, b(Blocks.STONE_BRICK_WALL)); set(l, x, FLOOR + 2, z, b(Blocks.LANTERN)); }

    /** Left: lantern-lined stone path. Right: garden walk with cherry trees. Both at FLOOR, rail over the gorge. */
    static void terraces(ServerLevel l) {
        BlockState[] path = {b(Blocks.STONE_BRICKS), b(Blocks.STONE_BRICKS), b(Blocks.CRACKED_STONE_BRICKS), b(Blocks.MOSSY_STONE_BRICKS), b(Blocks.COBBLESTONE)};
        for (int z = Z0; z <= Z1; z++) for (int side = -1; side <= 1; side += 2) {
            for (int a = 8; a <= 15; a++) {
                int x = side * a;
                set(l, x, FLOOR, z, side < 0 || a <= 10 ? path[Math.floorMod(x * 13 + z * 7, path.length)] : b(Blocks.GRASS_BLOCK));
                for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(l, x, y, z, b(Blocks.AIR));
            }
            if (Math.floorMod(z, 5) == 0) post(l, side * 8, z); else set(l, side * 8, FLOOR + 1, z, b(Blocks.STONE_BRICK_WALL));
        }
        // spawn balcony across the south end, lantern posts looking up the canyon (like the reference foreground)
        for (int z = Z1 - 10; z <= Z1; z++) for (int x = -15; x <= 15; x++) {
            set(l, x, FLOOR, z, Math.abs(x) < 3 && z > Z1 - 6 ? b(Blocks.CHISELED_STONE_BRICKS) : path[Math.floorMod(x * 13 + z * 7, path.length)]);
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(l, x, y, z, b(Blocks.AIR));
        }
        for (int x = -7; x <= 7; x++) { set(l, x, FLOOR + 1, Z1 - 11, b(Blocks.STONE_BRICKS)); if (Math.floorMod(x, 4) == 3) set(l, x, FLOOR + 2, Z1 - 11, b(Blocks.LANTERN)); }
        for (int x = -7; x <= 7; x++) for (int y = WATER - 2; y < FLOOR; y++) set(l, x, y, Z1 - 11, b(Blocks.STONE_BRICKS));
    }

    /** Wooden houses hung on the cliffs, lit windows and balconies. */
    static void houses(ServerLevel l, SimplexNoise n) {
        RandomSource r = RandomSource.create(11);
        for (int side = -1; side <= 1; side += 2) for (int z = Z0 + 6; z < Z1 - 16; z += 13) {
            int y0 = FLOOR + 1 + r.nextInt(5) * 7;
            if (y0 == FLOOR + 1 && side > 0) y0 += 7;                       // keep the garden walk open
            if (Math.abs(z - PORTALS[MUNDO][1]) < 9 && y0 < FLOOR + 14) y0 += 14;  // keep portal arches clear
            int f = face(n, side, y0, z + side * 3);
            house(l, side, f, y0, z + (side > 0 ? 6 : 0));
        }
    }

    static void house(ServerLevel l, int side, int f, int y0, int z0) {
        int in = side < 0 ? 1 : -1;                                          // toward canyon center
        for (int d = -3; d <= 5; d++) for (int w = 0; w <= 6; w++) for (int h = 0; h <= 6; h++) {
            int x = f + in * d, y = y0 + h, z = z0 + w;
            boolean edge = w == 0 || w == 6 || d == 5;
            BlockState s;
            if (d > 4) s = h == 0 ? b(Blocks.SPRUCE_PLANKS) : h == 1 && (w == 0 || w == 6) ? b(Blocks.SPRUCE_FENCE) : b(Blocks.AIR);
            else if (h == 0) s = b(Blocks.SPRUCE_PLANKS);
            else if (h == 5) s = b(Blocks.DARK_OAK_PLANKS);
            else if (h == 6) s = d >= 4 || w == 0 || w == 6 ? b(Blocks.AIR) : b(Blocks.SPRUCE_SLAB);
            else if ((w == 0 || w == 6) && (d == 4 || d == -3)) s = b(Blocks.DARK_OAK_LOG);
            else if (edge || d == 4) s = (h == 2 || h == 3) && Math.floorMod(w + d, 2) == 1 ? b(Blocks.ORANGE_STAINED_GLASS) : b(Blocks.SPRUCE_PLANKS);
            else s = h == 1 && w == 3 && d == 0 ? b(Blocks.LANTERN) : h == 3 && w == 3 && d == 1 ? b(Blocks.LIGHT) : b(Blocks.AIR);
            set(l, x, y, z, s);
        }
        // balcony lanterns and struts under the porch
        set(l, f + in * 5, y0 + 2, z0, b(Blocks.LANTERN));
        set(l, f + in * 5, y0 + 2, z0 + 6, b(Blocks.LANTERN));
        for (int h = 1; h <= 3; h++) { set(l, f + in * 4, y0 - h, z0, b(Blocks.SPRUCE_FENCE)); set(l, f + in * 4, y0 - h, z0 + 6, b(Blocks.SPRUCE_FENCE)); }
    }

    /** A low crossing at mid canyon and a high arched bridge with a tower, wall to wall. */
    static void bridges(ServerLevel l) {
        for (int z = OZ + 18; z <= OZ + 22; z++) for (int x = -8; x <= 8; x++) {
            set(l, x, FLOOR, z, b(Blocks.STONE_BRICKS));
            set(l, x, FLOOR - 1, z, b(Blocks.STONE_BRICK_SLAB).setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
            if (z == OZ + 18 || z == OZ + 22) { set(l, x, FLOOR + 1, z, b(Blocks.STONE_BRICK_WALL)); if (Math.floorMod(x, 4) == 0) set(l, x, FLOOR + 2, z, b(Blocks.LANTERN)); }
        }
        int hy = FLOOR + 18, bz = OZ - 35;
        for (int x = -32; x <= 32; x++) for (int z = bz - 2; z <= bz + 2; z++) {
            set(l, x, hy, z, b(Blocks.STONE_BRICKS));
            if (Math.abs(z - bz) == 2) {
                set(l, x, hy + 1, z, b(Blocks.STONE_BRICK_WALL));
                if (Math.floorMod(x, 4) == 0) set(l, x, hy + 2, z, b(Blocks.LANTERN));
            }
            // arches: a solid band under the deck, opened every 6 blocks
            int ax = Math.floorMod(x, 6);
            if (ax != 3 && ax != 2 && ax != 4) set(l, x, hy - 1, z, b(Blocks.STONE_BRICKS));
            if (ax == 0) { set(l, x, hy - 2, z, b(Blocks.STONE_BRICKS)); if (z == bz) { set(l, x, hy - 3, z, b(Blocks.CHAIN)); set(l, x, hy - 4, z, b(Blocks.LANTERN).setValue(LanternBlock.HANGING, true)); } }
        }
        // tower rising from the river through the bridge
        for (int y = WATER - 4; y <= hy + 16; y++) for (int x = -3; x <= 3; x++) for (int z = bz - 3; z <= bz + 3; z++) {
            boolean shell = Math.abs(x) == 3 || Math.abs(z - bz) == 3;
            if (y > hy && y < hy + 3 && (x == 0 || z == bz)) { set(l, x, y, z, b(Blocks.AIR)); continue; }   // walk-through on the deck
            if (shell) set(l, x, y, z, (y - hy) % 5 == 3 && (x == 0 || z == bz) ? b(Blocks.ORANGE_STAINED_GLASS) : b(Blocks.STONE_BRICKS));
            else if (y == hy) set(l, x, y, z, b(Blocks.STONE_BRICKS));
            else set(l, x, y, z, y % 5 == 0 && x == 0 && z == bz ? b(Blocks.LIGHT) : b(Blocks.AIR));
        }
        for (int k = 0; k <= 4; k++) for (int x = -4 + k; x <= 4 - k; x++) for (int z = bz - 4 + k; z <= bz + 4 - k; z++)
            set(l, x, hy + 17 + k, z, k == 4 ? b(Blocks.LANTERN) : b(Blocks.DARK_OAK_PLANKS));
    }

    static void tree(ServerLevel l, int x, int y, int z, RandomSource r) {
        l.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(net.minecraft.data.worldgen.features.TreeFeatures.CHERRY)
            .ifPresent(h -> h.value().place(l, l.getChunkSource().getGenerator(), r, new BlockPos(x, y, z)));
    }

    /** Cherry trees, petals and vines. */
    static void greenery(ServerLevel l) {
        RandomSource r = RandomSource.create(5);
        for (int z = Z0 + 4; z < Z1 - 12; z += 11) if (Math.abs(z - PORTALS[PVP][1]) > 7 && Math.abs(z - (OZ + 20)) > 4) tree(l, 13, FLOOR + 1, z, r);
        for (int z = Z0; z <= Z1; z += 9) { tree(l, -38 - r.nextInt(3), TOP + 1, z, r); tree(l, 38 + r.nextInt(3), TOP + 1, z + 4, r); }
        for (int z = Z0; z <= Z1; z++) for (int a = 9; a <= 15; a++) for (int side = -1; side <= 1; side += 2)
            if (r.nextInt(9) == 0 && air(l, side * a, FLOOR + 1, z)) set(l, side * a, FLOOR + 1, z, b(Blocks.PINK_PETALS));
        // vines down the cliffs
        for (int z = Z0; z <= Z1; z += 2) for (int side = -1; side <= 1; side += 2) {
            if (r.nextInt(3) != 0) continue;
            int y = FLOOR + 12 + r.nextInt(TOP - FLOOR - 20), x = 0;
            while (side * x < 60 && air(l, x, y, z)) x += side;
            int len = 4 + r.nextInt(12);
            var prop = side < 0 ? net.minecraft.world.level.block.VineBlock.WEST : net.minecraft.world.level.block.VineBlock.EAST;
            for (int i = 0; i < len && air(l, x - side, y - i, z) && !air(l, x, y - i, z); i++) set(l, x - side, y - i, z, b(Blocks.VINE).setValue(prop, true));
        }
    }

    /** Invisible light blocks fill the canyon: bright under a night sky. */
    static void lights(ServerLevel l) {
        for (int x = -40; x <= 40; x += 6) for (int z = Z0; z <= Z1; z += 6) for (int y = FLOOR + 2; y <= TOP; y += 6)
            if (air(l, x, y, z)) set(l, x, y, z, b(Blocks.LIGHT));
        for (int z = Z0; z <= Z1; z += 4) for (int x = -6; x <= 6; x += 6) if (air(l, x, WATER + 2, z)) set(l, x, WATER + 2, z, b(Blocks.LIGHT));
    }

    /** Obsidian-framed nether-portal veil (a valid shape, so it stays); travel is ours, vanilla's is cancelled. */
    static void portal(ServerLevel l, int i) {
        int cx = PORTALS[i][0], cz = PORTALS[i][1];
        boolean alongX = i == PARCELAS;
        int back = i == MUNDO ? -1 : 1;
        if (alongX) for (int x = -8; x <= 8; x++) for (int z = Z0 + 1; z <= Z0 + 12; z++) {   // landing over the river
            set(l, x, FLOOR, z, b(Blocks.POLISHED_DEEPSLATE));
            for (int y = FLOOR + 1; y <= FLOOR + 12; y++) set(l, x, y, z, b(Blocks.AIR));
        }
        else for (int s = -5; s <= 5; s++) for (int d = 1; d <= 6; d++) for (int y = FLOOR + 1; y <= FLOOR + 12; y++)  // recess in the cliff
            set(l, cx + back * d, y, cz + s, d == 6 || Math.abs(s) == 5 || y == FLOOR + 12 ? b(Blocks.POLISHED_DEEPSLATE) : d == 5 && y % 3 == 0 ? b(Blocks.LIGHT) : b(Blocks.AIR));
        for (int s = -5; s <= 5; s++) for (int y = FLOOR; y <= FLOOR + 11; y++) {
            int x = alongX ? cx + s : cx, z = alongX ? cz : cz + s;
            boolean outer = Math.abs(s) == 5 || y == FLOOR + 11;
            boolean frame = Math.abs(s) == 4 || y == FLOOR || y == FLOOR + 10;
            BlockState st = outer ? (y == FLOOR + 11 && s % 2 == 0 ? b(Blocks.OCHRE_FROGLIGHT) : b(Blocks.POLISHED_DEEPSLATE_WALL))
                : frame ? b(Blocks.OBSIDIAN)
                : b(Blocks.NETHER_PORTAL).setValue(net.minecraft.world.level.block.NetherPortalBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
            if (outer && y < FLOOR + 11 && !alongX) st = b(Blocks.POLISHED_DEEPSLATE);
            l.setBlock(new BlockPos(x, y, z), st, 18);
        }
        set(l, alongX ? cx - 6 : cx, FLOOR + 1, alongX ? cz : cz - 6, b(Blocks.LANTERN));
        set(l, alongX ? cx + 6 : cx, FLOOR + 1, alongX ? cz : cz + 6, b(Blocks.LANTERN));
    }

    // ---------------------------------------------------------------- runtime

    static int portalAt(ServerPlayer p) {
        for (int i = 0; i < 3; i++) {
            int cx = PORTALS[i][0], cz = PORTALS[i][1];
            AABB box = i == PARCELAS ? new AABB(cx - 3, FLOOR, cz - 0.2, cx + 4, FLOOR + 3, cz + 1.2) : new AABB(cx - 0.2, FLOOR, cz - 3, cx + 1.2, FLOOR + 3, cz + 4);
            if (box.intersects(p.getBoundingBox())) return i;
        }
        return -1;
    }

    /** The veils are real nether portals: never let vanilla send anyone to the Nether from here. */
    @SubscribeEvent
    public static void onTravel(net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent e) {
        if (e.getEntity().level().dimension() == WORLD) e.setCanceled(true);
    }

    static void enter(ServerPlayer p, int route) {
        switch (route) {
            case MUNDO -> Plots.handle(p, NetworkMod.GO_WORLD, "");
            case PARCELAS -> Plots.handle(p, NetworkMod.GO_PLOT, "");
            default -> { Fx.err(p, "PVP", "Las arenas se están construyendo."); p.teleportTo(p.getX() - 3, FLOOR + 1, p.getZ()); }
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
            for (int[] pt : PORTALS) l.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, pt[0] + 0.5, FLOOR + 5, pt[1] + 0.5, 3, 2, 3, 2, 0.01);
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
