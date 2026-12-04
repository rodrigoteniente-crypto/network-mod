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
    static final int VERSION = 10, OZ = 3000, TOP = 230, DEPTH = 150, FLOOR = TOP, DROP = TOP - 70, RX = 40, RZ = 24;
    /** Shaft centers (x, z); index = route. You jump in to travel. */
    static final int[][] PORTALS = {{-18, OZ}, {0, OZ}, {18, OZ}};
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
        p.teleportTo(l, 0.5, TOP + 1, OZ + 20.5, 180, 0);
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static boolean air(ServerLevel l, int x, int y, int z) { return l.getBlockState(new BlockPos(x, y, z)).isAir(); }

    // ---------------------------------------------------------------- build

    static final BlockState WALL = Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState();
    /** Roof lamps (flicker) and tower-top beacons (blink); deterministic so they're known without saving. */
    static final java.util.List<BlockPos> LAMPS = new java.util.ArrayList<>(), BEACONS = new java.util.ArrayList<>();
    static final java.util.List<int[]> TOWERS = new java.util.ArrayList<>();
    static {
        for (int x = -RX + 4; x <= RX - 4; x += 8) for (int z = OZ - RZ + 4; z <= OZ + RZ - 4; z += 8)
            if (shaft(x) < 0 || Math.abs(z - OZ) > 6) LAMPS.add(new BlockPos(x, TOP, z));
        RandomSource r = RandomSource.create(3000);
        for (int gx = -150; gx <= 150; gx += 34) for (int gz = -150; gz <= 150; gz += 34) {
            int x = gx + r.nextInt(10) - 5, z = OZ + gz + r.nextInt(10) - 5, w = 9 + r.nextInt(9), d = 9 + r.nextInt(9);
            int top = TOP - 30 + r.nextInt(90), skin = r.nextInt(4);
            if (Math.abs(x) < RX + w + 6 && Math.abs(z - OZ) < RZ + d + 6) continue;
            TOWERS.add(new int[]{x, z, w, d, top, skin});
            BEACONS.add(new BlockPos(x + w / 2, top + 1, z + d / 2));
        }
    }

    static void build(ServerLevel l, int from) {
        for (int cx = -4; cx <= 3; cx++) {                                   // release older lobbies
            for (int cz = -1; cz <= 0; cz++) l.setChunkForced(cx, cz, false);
            for (int cz = 936 >> 4; cz <= 1064 >> 4; cz++) l.setChunkForced(cx, cz, false);
            for (int cz = 1924 >> 4; cz <= 2076 >> 4; cz++) l.setChunkForced(cx, cz, false);
            for (int cz = (OZ - RZ - 8) >> 4; cz <= (OZ + RZ + 8) >> 4; cz++) l.setChunkForced(cx, cz, true);
        }
        for (int x = -RX - 1; x <= RX + 1; x++) { int fx = x; PENDING.add(() -> slice(l, fx)); }
        PENDING.add(() -> roof(l));
        for (int i = 0; i < 3; i++) { int fi = i; PENDING.add(() -> portal(l, fi)); }
        PENDING.add(() -> billboards(l));
        if (from < 9) for (int[] t : TOWERS) PENDING.add(() -> tower(l, t));
    }

    static final BlockState[] SKINS = {b(Blocks.GRAY_TERRACOTTA), b(Blocks.LIGHT_GRAY_TERRACOTTA), b(Blocks.BROWN_TERRACOTTA), b(Blocks.GRAY_CONCRETE)};

    /** A plain tower shell around the roof: rows of windows, some lit warm, some cool, most dark. */
    static void tower(ServerLevel l, int[] t) {
        int x0 = t[0], z0 = t[1], w = t[2], d = t[3], top = t[4];
        BlockState skin = SKINS[t[5]];
        for (int y = TOP - 100; y <= top; y++) for (int a = 0; a < w; a++) for (int c = 0; c < d; c++) {
            boolean side = a == 0 || a == w - 1 || c == 0 || c == d - 1;
            if (y < top && !side) continue;
            BlockState s = skin;
            int along = (a == 0 || a == w - 1) ? c : a;
            if (y < top && side && along % 3 == 1 && Math.floorMod(y, 4) != 0 && along > 0 && along < Math.max(w, d) - 1) {
                int h = Math.floorMod((x0 + a) * 73 + (z0 + c) * 31 + (y / 4) * 17, 20);
                s = h < 4 ? b(Blocks.OCHRE_FROGLIGHT) : h == 4 ? b(Blocks.SEA_LANTERN) : h == 5 ? b(Blocks.PEARLESCENT_FROGLIGHT) : b(Blocks.BLACK_STAINED_GLASS);
            }
            if (y == top) s = b(Blocks.SMOOTH_STONE);
            set(l, x0 + a, y, z0 + c, s);
        }
        set(l, x0 + w / 2, top + 1, z0 + d / 2, b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
    }

    /** Which shaft a column belongs to (|dx|,|dz| <= 12), or -1. */
    static int shaft(int x) { for (int i = 0; i < 3; i++) if (Math.abs(x - PORTALS[i][0]) <= 9) return i; return -1; }

    /** Liminal building: one plain block with three 9x9 shafts, rows of recessed windows dropping into the dark. */
    static void slice(ServerLevel l, int x) {
        int i = shaft(x);
        for (int z = OZ - RZ - 1; z <= OZ + RZ + 1; z++) {
            boolean edge = Math.abs(x) == RX + 1 || Math.abs(z - OZ) == RZ + 1;
            for (int y = TOP - DEPTH; y <= TOP + 6; y++) {
                BlockState s = b(Blocks.AIR);
                if (y == TOP && !edge) s = b(Blocks.SMOOTH_STONE);
                else if (edge && y <= TOP + 1 && y >= TOP - 2) s = WALL;      // parapet
                else if (y < TOP && i >= 0 && Math.abs(z - OZ) <= 9) s = cell(x - PORTALS[i][0], y, z - OZ);
                set(l, x, y, z, s);
            }
        }
    }

    static BlockState cell(int dx, int y, int dz) {
        int ax = Math.abs(dx), az = Math.abs(dz);
        if (ax <= 4 && az <= 4 && y >= TOP - 1) return b(Blocks.SMOOTH_STONE);    // shafts are capped now
        if (ax <= 4 && az <= 4) return y % 12 == 0 && y > TOP - 60 && dx == 0 && dz == 0 ? b(Blocks.LIGHT) : b(Blocks.AIR);
        int depth, along;
        if (ax <= 4) { depth = az - 4; along = dx; } else if (az <= 4) { depth = ax - 4; along = dz; } else return WALL;
        boolean win = (Math.abs(along) == 2 || Math.abs(along) == 3) && Math.floorMod(TOP - y, 5) >= 2 && Math.floorMod(TOP - y, 5) <= 3 && y < TOP - 3;
        if (!win || depth > 3) return WALL;
        if (depth == 1) return b(Blocks.AIR);
        if (depth == 2) return b(Blocks.GLASS);
        return Math.floorMod(y * 7 + dx * 13 + dz * 5, 6) == 0 ? b(Blocks.LIGHT) : b(Blocks.AIR);   // some rooms are lit
    }

    static final int PW = 3, PH = 8;   // portal half-width (interior) and interior height

    /** A dark stone gate; the swirling surface is drawn by the client (PortalFx). */
    static void portal(ServerLevel l, int i) {
        int cx = PORTALS[i][0], cz = PORTALS[i][1];
        for (int dx = -PW - 1; dx <= PW + 1; dx++) for (int y = TOP + 1; y <= TOP + PH + 1; y++) {
            boolean frame = Math.abs(dx) == PW + 1 || y == TOP + PH + 1;
            set(l, cx + dx, y, cz, frame ? b(Blocks.POLISHED_DEEPSLATE) : b(Blocks.AIR));
        }
        for (int dx = -PW - 2; dx <= PW + 2; dx++) for (int dz = -2; dz <= 2; dz++) set(l, cx + dx, TOP, cz + dz, b(Blocks.POLISHED_DEEPSLATE));
        for (int s2 = -1; s2 <= 1; s2 += 2) {
            set(l, cx + s2 * (PW + 1), TOP + PH + 2, cz, b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
            set(l, cx + s2 * (PW + 2), TOP + 1, cz + 1, b(Blocks.LANTERN));
        }
    }

    /** Dark boards behind the neon text (text itself is client-rendered, animated). */
    static final int SIGN_Y = TOP + 16, SIGN_Z = OZ - 8, SIGN2_X = RX - 2;
    static void billboards(ServerLevel l) {
        for (int x = -26; x <= 26; x++) for (int y = SIGN_Y - 3; y <= SIGN_Y + 4; y++) set(l, x, y, SIGN_Z, b(Blocks.BLACK_CONCRETE));
        for (int x : new int[]{-20, 20}) for (int y = TOP + 1; y < SIGN_Y - 3; y++) set(l, x, y, SIGN_Z, b(Blocks.POLISHED_BLACKSTONE_WALL));
        for (int z = OZ - 14; z <= OZ + 14; z++) for (int y = TOP + 5; y <= TOP + 11; y++) set(l, SIGN2_X, y, z, b(Blocks.BLACK_CONCRETE));
    }

    /** Empty rooftop: a stairwell box with a door that goes nowhere, soft even light. */
    static void roof(ServerLevel l) {
        for (int[] c : new int[][]{{-32, OZ + 14}, {30, OZ - 18}}) {
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 1; y <= 4; y++)
                set(l, c[0] + x, TOP + y, c[1] + z, y == 4 ? b(Blocks.SMOOTH_STONE) : WALL);
            set(l, c[0] + 2, TOP + 1, c[1] + 4, b(Blocks.IRON_DOOR));
            set(l, c[0] + 2, TOP + 2, c[1] + 4, b(Blocks.IRON_DOOR).setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
        for (BlockPos p : LAMPS) set(l, p.getX(), p.getY(), p.getZ(), b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
        for (int x = -RX; x <= RX; x += 8) for (int z = OZ - RZ; z <= OZ + RZ; z += 8) if (air(l, x, TOP + 4, z)) set(l, x, TOP + 4, z, b(Blocks.LIGHT));
    }

    // ---------------------------------------------------------------- runtime

    /** Standing inside a portal opening? */
    static int portalAt(ServerPlayer p) {
        for (int i = 0; i < 3; i++)
            if (Math.abs(p.getX() - PORTALS[i][0] - 0.5) <= PW + 0.2 && p.getZ() > OZ - 0.2 && p.getZ() < OZ + 1.2 && p.getY() > TOP && p.getY() < TOP + PH) return i;
        return -1;
    }

    /** The veils are real nether portals: never let vanilla send anyone to the Nether from here. */
    @SubscribeEvent
    public static void onTravel(net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent e) {
        if (e.getEntity().level().dimension() == WORLD) e.setCanceled(true);
    }

    static void enter(ServerPlayer p, int route) {
        p.fallDistance = 0;
        p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        switch (route) {
            case MUNDO -> Plots.handle(p, NetworkMod.GO_WORLD, "");
            case PARCELAS -> Plots.handle(p, NetworkMod.GO_PLOT, "");
            default -> { Fx.err(p, "PVP", "Las arenas se están construyendo."); send(p); }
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
        if (d.built < VERSION) { build(l, d.built); d.built = VERSION; d.setDirty(); }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        for (int i = 0; i < 3 && !PENDING.isEmpty(); i++) PENDING.poll().run();
        MinecraftServer s = e.getServer();
        if (s.getTickCount() % 5 == 0 && s.getLevel(WORLD) instanceof ServerLevel l)
            for (ServerPlayer p : java.util.List.copyOf(l.players())) { int r = portalAt(p); if (r >= 0) enter(p, r); else if (p.getY() < TOP - DEPTH) send(p); }
        if (s.getTickCount() % 20 == 0 && s.getLevel(WORLD) instanceof ServerLevel l && !l.players().isEmpty())
            
        if (PENDING.isEmpty() && s.getLevel(WORLD) instanceof ServerLevel l && !l.players().isEmpty()) {
            var lit = net.minecraft.world.level.block.RedstoneLampBlock.LIT;
            BlockState on = b(Blocks.REDSTONE_LAMP).setValue(lit, true), off = b(Blocks.REDSTONE_LAMP);
            // fluorescent flicker: a lamp or two stutters, then comes back
            if (s.getTickCount() % 3 == 0) for (BlockPos p : LAMPS) if (l.getBlockState(p).is(Blocks.REDSTONE_LAMP) && !l.getBlockState(p).getValue(lit)) l.setBlock(p, on, 2);
            if (l.random.nextInt(6) == 0) { BlockPos p = LAMPS.get(l.random.nextInt(LAMPS.size())); if (l.getBlockState(p).is(Blocks.REDSTONE_LAMP)) l.setBlock(p, off, 2); }
            // aviation lights on every tower blink together
            if (s.getTickCount() % 20 == 0) { boolean b = s.getTickCount() % 40 == 0; for (BlockPos p : BEACONS) if (l.isLoaded(p)) l.setBlock(p, b ? on : off, 2); }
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
