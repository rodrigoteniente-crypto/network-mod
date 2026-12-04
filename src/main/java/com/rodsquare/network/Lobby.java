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
    static final int VERSION = 11, OZ = 4000, FLOOR = 64, TOP = FLOOR, PW = 2, PH = 5;
    /** Gate centers (x, z); index = route. */
    static final int[][] PORTALS = {{-12, OZ - 24}, {0, OZ - 24}, {12, OZ - 24}};
    static final int MUNDO = 0, PVP = 1, PARCELAS = 2;
    static final Block[] LINE = {Blocks.LIME_CONCRETE, Blocks.RED_CONCRETE, Blocks.YELLOW_CONCRETE};
    static final int TRACK_Z = OZ + 10, X0 = -24, X1 = 24;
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
        p.teleportTo(l, 0.5, FLOOR + 1, OZ + 4.5, 180, 0);
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }
    static void fill(ServerLevel l, int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(l, x, y, z, s);
    }
    static BlockState stair(Block blk, Direction f) { return blk.defaultBlockState().setValue(StairBlock.FACING, f); }

    // ---------------------------------------------------------------- build

    static void build(ServerLevel l) {
        for (int cx = -4; cx <= 3; cx++) for (int cz = (3000 - 40) >> 4; cz <= (3000 + 40) >> 4; cz++) l.setChunkForced(cx, cz, false);  // previous lobby
        for (int cx = -10; cx <= 12; cx++) for (int cz = (OZ - 32) >> 4; cz <= (OZ + 16) >> 4; cz++) l.setChunkForced(cx, cz, true);
        PENDING.add(() -> shell(l));
        PENDING.add(() -> tunnel(l));
        PENDING.add(() -> platform(l));
        PENDING.add(() -> hall(l));
        for (int i = 0; i < 3; i++) { int fi = i; PENDING.add(() -> corridor(l, fi)); }
        PENDING.add(() -> lines(l));
        PENDING.add(() -> details(l));
    }

    /** Solid box with the station carved out of it. */
    static void shell(ServerLevel l) {
        fill(l, X0 - 1, FLOOR - 4, OZ - 28, X1 + 1, FLOOR + 10, OZ + 16, b(Blocks.POLISHED_DEEPSLATE));
        fill(l, X0, FLOOR + 1, OZ - 14, X1, FLOOR + 8, OZ + 7, b(Blocks.AIR));                   // hall + platform volume
        fill(l, X0, FLOOR, OZ - 14, X1, FLOOR, OZ + 7, b(Blocks.POLISHED_ANDESITE));
        for (int x = X0; x <= X1; x++) for (int z = OZ - 14; z <= OZ + 7; z++)
            if (Math.floorMod(x + z, 2) == 0) set(l, x, FLOOR, z, b(Blocks.SMOOTH_STONE));      // checker tiles
        // tiled walls: dark base, white tile, a black band
        for (int y = FLOOR + 1; y <= FLOOR + 8; y++) {
            BlockState w = y <= FLOOR + 1 ? b(Blocks.POLISHED_DEEPSLATE) : y == FLOOR + 4 ? b(Blocks.BLACK_CONCRETE) : b(Blocks.WHITE_CONCRETE);
            for (int z = OZ - 14; z <= OZ + 7; z++) { set(l, X0 - 1, y, z, w); set(l, X1 + 1, y, z, w); }
            for (int x = X0; x <= X1; x++) set(l, x, y, OZ - 15, w);
        }
        fill(l, X0, FLOOR + 9, OZ - 14, X1, FLOOR + 9, OZ + 7, b(Blocks.SMOOTH_QUARTZ));           // ceiling
        // fluorescent strips + invisible fill light: bright everywhere, no dark corners
        for (int x = X0 + 2; x <= X1 - 2; x++) for (int z = OZ - 12; z <= OZ + 6; z += 6) if (Math.floorMod(x, 4) != 0) set(l, x, FLOOR + 9, z, b(Blocks.SEA_LANTERN));
        for (int x = X0 + 2; x <= X1; x += 5) for (int z = OZ - 13; z <= OZ + 6; z += 5) set(l, x, FLOOR + 6, z, b(Blocks.LIGHT));
    }

    /** Track trench and the long dark tunnel the train comes out of. */
    static void tunnel(ServerLevel l) {
        for (int x = -140; x <= 190; x++) {
            for (int z = OZ + 7; z <= OZ + 15; z++) for (int y = FLOOR - 3; y <= FLOOR + 6; y++) {
                boolean in = z >= OZ + 8 && z <= OZ + 14 && y >= FLOOR - 1 && y <= FLOOR + 5;
                boolean open = x >= X0 && x <= X1 && z == OZ + 7;       // platform side stays open inside the station
                if (open) continue;
                set(l, x, y, z, in ? b(Blocks.AIR) : b(x >= X0 && x <= X1 ? Blocks.WHITE_CONCRETE : Blocks.DEEPSLATE_TILES));
            }
            for (int z = OZ + 8; z <= OZ + 14; z++) set(l, x, FLOOR - 2, z, b(Blocks.GRAVEL));
            for (int z = OZ + 9; z <= OZ + 12; z++) if (Math.floorMod(x, 2) == 0) set(l, x, FLOOR - 2, z, b(Blocks.SPRUCE_PLANKS));   // sleepers
            set(l, x, FLOOR - 1, OZ + 9, b(Blocks.RAIL).setValue(net.minecraft.world.level.block.RailBlock.SHAPE, net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST));
            set(l, x, FLOOR - 1, OZ + 12, b(Blocks.RAIL).setValue(net.minecraft.world.level.block.RailBlock.SHAPE, net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST));
            if (Math.abs(x) > X1 + 2 && Math.floorMod(x, 12) == 0) set(l, x, FLOOR + 4, OZ + 14, b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
        }
        for (int x = X0; x <= X1; x += 4) set(l, x, FLOOR + 5, OZ + 13, b(Blocks.LIGHT));
        // signals at the tunnel mouths
        for (int x : new int[]{X0 + 1, X1 - 1}) { set(l, x, FLOOR + 4, OZ + 14, b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true)); set(l, x, FLOOR + 3, OZ + 14, b(Blocks.POLISHED_BLACKSTONE_WALL)); }
    }

    /** Platform edge: yellow tactile strip, benches with bins, columns, a line map on the back wall. */
    static void platform(ServerLevel l) {
        fill(l, X0, FLOOR, OZ + 7, X1, FLOOR, OZ + 7, b(Blocks.YELLOW_CONCRETE));
        fill(l, X0, FLOOR - 1, OZ + 7, X1, FLOOR - 1, OZ + 7, b(Blocks.POLISHED_DEEPSLATE));
        for (int x = X0 + 4; x <= X1 - 4; x += 8) {
            fill(l, x, FLOOR + 1, OZ + 1, x, FLOOR + 8, OZ + 1, b(Blocks.POLISHED_DEEPSLATE));      // column
            set(l, x, FLOOR + 6, OZ + 2, b(Blocks.LANTERN).setValue(LanternBlock.HANGING, false));
            set(l, x, FLOOR + 5, OZ + 2, b(Blocks.POLISHED_BLACKSTONE_WALL));
            if (Math.abs(x) > 3) {
                for (int d = 1; d <= 2; d++) { set(l, x - d, FLOOR + 1, OZ + 1, stair(Blocks.SPRUCE_STAIRS, Direction.NORTH)); set(l, x + d, FLOOR + 1, OZ + 1, stair(Blocks.SPRUCE_STAIRS, Direction.NORTH)); }
                set(l, x + 3, FLOOR + 1, OZ + 1, b(Blocks.CAULDRON));
                set(l, x - 3, FLOOR + 1, OZ + 1, b(Blocks.POTTED_FERN));
            }
        }
    }

    /** Hall between platform and gates: plants, a ticket booth, vending machines. */
    static void hall(ServerLevel l) {
        // half wall separating platform and hall, with a wide opening in the middle
        for (int x = X0; x <= X1; x++) if (Math.abs(x) > 8) {
            fill(l, x, FLOOR + 1, OZ - 1, x, FLOOR + 3, OZ - 1, b(Blocks.WHITE_CONCRETE));
            set(l, x, FLOOR + 4, OZ - 1, b(Blocks.SMOOTH_QUARTZ_SLAB));
        }
        // line map on that wall: three colored lines with white stops
        for (int i = 0; i < 3; i++) for (int x = 10; x <= 22; x++) {
            set(l, x, FLOOR + 1 + i, OZ, b(Math.floorMod(x, 4) == 0 ? Blocks.WHITE_CONCRETE : LINE[i]));
            set(l, -x, FLOOR + 1 + i, OZ, b(Math.floorMod(x, 4) == 0 ? Blocks.WHITE_CONCRETE : LINE[i]));
        }
        // vending machines on the west wall, ticket booth on the east
        for (int z : new int[]{OZ - 10, OZ - 6}) {
            set(l, X0, FLOOR + 1, z, b(Blocks.IRON_BLOCK)); set(l, X0, FLOOR + 2, z, b(Blocks.ORANGE_STAINED_GLASS)); set(l, X0, FLOOR + 3, z, b(Blocks.OCHRE_FROGLIGHT));
            set(l, X0, FLOOR + 1, z + 1, b(Blocks.IRON_BLOCK)); set(l, X0, FLOOR + 2, z + 1, b(Blocks.LIGHT_BLUE_STAINED_GLASS)); set(l, X0, FLOOR + 3, z + 1, b(Blocks.SEA_LANTERN));
        }
        fill(l, X1 - 2, FLOOR + 1, OZ - 11, X1, FLOOR + 1, OZ - 5, b(Blocks.DARK_OAK_PLANKS));
        fill(l, X1 - 2, FLOOR + 2, OZ - 11, X1 - 2, FLOOR + 3, OZ - 5, b(Blocks.GLASS_PANE));
        fill(l, X1 - 2, FLOOR + 4, OZ - 11, X1, FLOOR + 4, OZ - 5, b(Blocks.DARK_OAK_SLAB));
        set(l, X1 - 1, FLOOR + 3, OZ - 8, b(Blocks.LANTERN));
        for (int[] p : new int[][]{{-18, OZ - 3}, {18, OZ - 3}, {-6, OZ - 13}, {6, OZ - 13}}) { set(l, p[0], FLOOR + 1, p[1], b(Blocks.FLOWERING_AZALEA)); set(l, p[0], FLOOR + 2, p[1], b(Blocks.AZALEA_LEAVES)); }
    }

    /** One corridor per route, lit in its color, ending in a gate. */
    static void corridor(ServerLevel l, int i) {
        int cx = PORTALS[i][0];
        fill(l, cx - 3, FLOOR + 1, OZ - 27, cx + 3, FLOOR + 6, OZ - 15, b(Blocks.AIR));
        fill(l, cx - 3, FLOOR, OZ - 27, cx + 3, FLOOR, OZ - 15, b(Blocks.POLISHED_ANDESITE));
        fill(l, cx - 3, FLOOR + 7, OZ - 27, cx + 3, FLOOR + 7, OZ - 15, b(Blocks.SMOOTH_QUARTZ));
        for (int z = OZ - 27; z <= OZ - 15; z++) for (int y = FLOOR + 1; y <= FLOOR + 6; y++) {
            BlockState w = y == FLOOR + 4 ? b(LINE[i]) : y <= FLOOR + 1 ? b(Blocks.POLISHED_DEEPSLATE) : b(Blocks.WHITE_CONCRETE);
            set(l, cx - 4, y, z, w); set(l, cx + 4, y, z, w);
        }
        for (int z = OZ - 26; z <= OZ - 16; z += 3) set(l, cx, FLOOR + 7, z, b(Blocks.SEA_LANTERN));
        for (int z = OZ - 26; z <= OZ - 16; z += 4) set(l, cx, FLOOR + 4, z, b(Blocks.LIGHT));
        // gate frame
        for (int dx = -PW - 1; dx <= PW + 1; dx++) for (int y = FLOOR + 1; y <= FLOOR + PH + 1; y++) {
            boolean frame = Math.abs(dx) == PW + 1 || y == FLOOR + PH + 1;
            set(l, cx + dx, y, OZ - 24, frame ? b(Blocks.POLISHED_DEEPSLATE) : b(Blocks.AIR));
        }
        set(l, cx - PW - 1, FLOOR + PH + 2, OZ - 24, b(LINE[i])); set(l, cx + PW + 1, FLOOR + PH + 2, OZ - 24, b(LINE[i]));
        // open archway from the hall
        fill(l, cx - 3, FLOOR + 1, OZ - 15, cx + 3, FLOOR + 6, OZ - 15, b(Blocks.AIR));
    }

    /** Colored lines on the floor: start together at the platform, split toward each gate. */
    static void lines(ServerLevel l) {
        int[] start = {-2, 0, 2};
        for (int i = 0; i < 3; i++) {
            int sx = start[i], gx = PORTALS[i][0];
            for (int z = OZ + 3; z >= OZ - 6; z--) set(l, sx, FLOOR, z, b(LINE[i]));
            for (int x = Math.min(sx, gx); x <= Math.max(sx, gx); x++) set(l, x, FLOOR, OZ - 6 - i, b(LINE[i]));
            for (int z = OZ - 6; z >= OZ - 6 - i; z--) set(l, sx, FLOOR, z, b(LINE[i]));
            for (int z = OZ - 6 - i; z >= OZ - 23; z--) for (int w = -1; w <= 1; w++) if (z < OZ - 14 || w == 0) set(l, gx + w, FLOOR, z, b(LINE[i]));
        }
    }

    /** Small things that make it feel used: posters (colored blocks), clocks, cones. */
    static void details(ServerLevel l) {
        for (int x : new int[]{-21, -6, 6, 21}) {   // poster frames on the back wall
            fill(l, x - 1, FLOOR + 5, OZ - 15, x + 1, FLOOR + 7, OZ - 15, b(Blocks.BLACK_CONCRETE));
            set(l, x, FLOOR + 6, OZ - 15, b(x < 0 ? Blocks.PURPLE_CONCRETE : Blocks.CYAN_CONCRETE));
        }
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
            default -> { Fx.err(p, "PVP", "Las arenas se están construyendo."); p.teleportTo(p.getX(), FLOOR + 1, PORTALS[PVP][1] + 5.5); }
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
