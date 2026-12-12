package com.rodsquare.network;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * NETWORK's comings and goings. Joining: you fall down the intro shaft and land in your room (see Rooms).
 * From the room's computer you go to the city (Plots), whose centre (CityPlan) is the meeting point: the alley,
 * the square with the giant screens, and the pozo you jump into to reach EL POZO. Dying brings you back to your room.
 * Builds are queued in PENDING and run a slice per tick.
 */
public final class Lobby extends SavedData {
    /** The lobby dimension now holds the rooms and the intro shaft. */
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "lobby"));
    static final int VERSION = 25, CENTER = 12, WAYS = 2;   // 4: the flat and its hall; 6 (0.70): the centre redone, minimal, with its four corridors (the ways are part of it now)
    static final ArrayDeque<Runnable> PENDING = new ArrayDeque<>();
    int built, plotCity, center, ways;

    static Lobby of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Lobby::new, (t, p) -> {
            Lobby d = new Lobby(); d.built = t.getInt("built"); d.plotCity = t.getInt("plotCity"); d.center = t.getInt("center"); d.ways = t.getInt("ways"); return d;
        }, null), "network_lobby");
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("built", built); t.putInt("plotCity", plotCity); t.putInt("center", center); t.putInt("ways", ways); return t; }

    /** Home is your room. */
    /** Where you start: your parcel if you have one, your room if you do not. */
    static void send(ServerPlayer p) { p.setNoGravity(false); if (Plots.hasHome(p)) Plots.arrive(p, true); else entry(p); }

    /** Players looking at the entry menu: they wait under the square, where the lift will come for them, and see the city from the air. */
    static final java.util.Set<UUID> ENTRY = new java.util.HashSet<>();

    /** You have just come in (or died without a house): the NETWORK menu over the city, and from it into the city or home. */
    static void entry(ServerPlayer p) {
        ServerLevel city = p.server.getLevel(Plots.WORLD);
        if (city == null) { Rooms.send(p); return; }
        p.setNoGravity(true);
        p.teleportTo(city, CityPlan.CX + 0.5, CityPlan.G - 70, CityPlan.CZ + 0.5, 180, 0);
        p.setDeltaMovement(0, 0, 0);
        p.hurtMarked = true;
        ENTRY.add(p.getUUID());
        Rooms.pc(p);
    }

    static void entryGo(ServerPlayer p, String to) {
        if (!ENTRY.remove(p.getUUID())) return;
        if (to.equals("home") && Plots.hasHome(p)) { p.setNoGravity(false); Plots.arrive(p, true); }
        else arriveLift(p, "city");   // already where the lift picks people up
    }

    static BlockState b(Block blk) { return blk.defaultBlockState(); }
    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    // ---------------------------------------------------------------- build

    /** Queues a plan's blocks, a slice per task. */
    static void queue(ServerLevel l, java.util.function.Consumer<CityPlan.Sink> plan) {
        var blocks = l.registryAccess().lookupOrThrow(Registries.BLOCK);
        Map<String, BlockState> cache = new HashMap<>();
        List<Runnable> batch = new ArrayList<>();
        plan.accept((x, y, z, st) -> {
            BlockState bs = cache.computeIfAbsent(st, k -> {
                try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(blocks, k, false).blockState(); }
                catch (Exception ex) { NetworkMod.LOG.error("bad block in plan: " + k); return b(Blocks.AIR); }
            });
            batch.add(() -> set(l, x, y, z, bs));
            if (batch.size() == 4000) { List<Runnable> run = new ArrayList<>(batch); PENDING.add(() -> run.forEach(Runnable::run)); batch.clear(); }
        });
        List<Runnable> run = new ArrayList<>(batch); PENDING.add(() -> run.forEach(Runnable::run));
    }

    /**
     * Clears what stands above `floor` in a box (x0..x1, z0..z1), a chunk a job: containers emptied first so nothing
     * drops, and what stands loose there (frames, stands) taken away. Not the box `keep` (x0, y0, z0, x1, z1), if any.
     */
    static BlockPos wayPos(int d, int u, int y, int v) { return new BlockPos(CityPlan.CX + CityPlan.ldx(d, u, v), y, CityPlan.CZ + CityPlan.ldz(d, u, v)); }
    static void wipeBox(ServerLevel l, int x0, int z0, int x1, int z1, int floor, int[] keep) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            int fcx = cx, fcz = cz;
            PENDING.add(() -> {
                var chunk = l.getChunk(fcx, fcz);
                BlockState air = b(Blocks.AIR);
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                var sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    var sec = sections[si];
                    if (sec == null || sec.hasOnlyAir()) continue;
                    int baseY = l.getSectionYFromSectionIndex(si) << 4;
                    for (int y = 0; y < 16; y++) {
                        int wy = baseY + y;
                        if (wy <= floor) continue;
                        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                            int wx = (fcx << 4) + x, wz = (fcz << 4) + z;
                            if (wx < x0 || wx > x1 || wz < z0 || wz > z1 || sec.getBlockState(x, y, z).isAir()) continue;
                            if (keep != null && wx >= keep[0] && wx <= keep[3] && wy >= keep[1] && wz >= keep[2] && wz <= keep[4]) continue;
                            at.set(wx, wy, wz);
                            var be = l.getBlockEntity(at);
                            if (be != null) net.minecraft.world.Clearable.tryClear(be);
                            l.setBlock(at, air, 2 | 16);
                        }
                    }
                }
                int bx0 = Math.max(x0, fcx << 4), bz0 = Math.max(z0, fcz << 4), bx1 = Math.min(x1, (fcx << 4) + 15), bz1 = Math.min(z1, (fcz << 4) + 15);
                for (Entity e : l.getEntities((Entity) null, new net.minecraft.world.phys.AABB(bx0, floor + 1, bz0, bx1 + 1, l.getMaxBuildHeight(), bz1 + 1), e -> !(e instanceof net.minecraft.world.entity.player.Player)))
                    if (keep == null || !(e.getX() >= keep[0] && e.getX() < keep[3] + 1 && e.getY() >= keep[1] && e.getZ() >= keep[2] && e.getZ() < keep[4] + 1)) e.discard();
            });
        }
    }

    /** Clears a chunk above `floor` (non-air blocks only; empty sections are skipped). */
    static void wipe(ServerLevel l, int cx, int cz, int floor) {
        var chunk = l.getChunk(cx, cz);
        BlockState air = b(Blocks.AIR);
        var sections = chunk.getSections();
        for (int si = 0; si < sections.length; si++) {
            var sec = sections[si];
            if (sec == null || sec.hasOnlyAir()) continue;
            int baseY = l.getSectionYFromSectionIndex(si) << 4;
            for (int y = 0; y < 16; y++) {
                int wy = baseY + y;
                if (wy <= floor) continue;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    if (sec.getBlockState(x, y, z).isAir()) continue;
                    l.setBlock(new BlockPos((cx << 4) + x, wy, (cz << 4) + z), air, 2 | 16);
                }
            }
        }
    }

    // ---------------------------------------------------------------- cars

    static final List<Display.BlockDisplay> TRAIN = new ArrayList<>();   // every moving display (cars)
    static final List<float[]> OFFSETS = new ArrayList<>();                // per display: car index, x/y/z offset
    static final List<int[]> CARS = new ArrayList<>();                      // per car: lane (+1 east, -1 west), start offset
    static final int SPAN = 400;   // cars loop over x in [-200, 200]
    /** They run on the street south of the city centre. */
    static final int CAR_Z = CityPlan.OZ + 64, CAR_Y = CityPlan.G + 1;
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
        d.setPos(0, CAR_Y + oy, CAR_Z);
        TRAIN.add(d);
        OFFSETS.add(new float[]{car, ox, oy, oz});
        l.addFreshEntity(d);
    }

    /** Ten cars, five each way, lights at the right ends. */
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

    /** Constant speed, looping; each lane on its side of the street. */
    static void moveTrain(long tick) {
        for (int i = 0; i < TRAIN.size(); i++) {
            float[] o = OFFSETS.get(i);
            int[] car = CARS.get((int) o[0]);
            float x = Math.floorMod(tick / 2 + car[1] * 2L, SPAN * 2) / 2f;          // 0.25 block/tick
            x = car[0] > 0 ? x - SPAN / 2f : SPAN / 2f - x;
            float z = CAR_Z + (car[0] > 0 ? 4 : 2);
            TRAIN.get(i).setPos(x + o[1], CAR_Y + o[2], z + o[3]);
        }
    }

    /** Stale car parts loaded from disk are dropped; the live cars are respawned when someone is around. */
    @SubscribeEvent
    public static void onEntityJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getEntity().getTags().contains("network_train") && !TRAIN.contains(e.getEntity())) e.setCanceled(true);
    }

    // ---------------------------------------------------------------- the pozo and the PVP door

    static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    /** Players falling down the pozo: ticks since they went in. */
    static final Map<UUID, Integer> DROP = new HashMap<>();

    static boolean overPozo(double x, double z) {
        return Math.abs(x - (CityPlan.CX + 0.5)) < CityPlan.POZO_R + 1 && Math.abs(z - (CityPlan.CZ + 0.5)) < CityPlan.POZO_R + 1;
    }

    // The lift: one cabin for everybody. It waits at the top with its gate open; someone picks a destination on its
    // computer and five seconds later it goes down with whoever is inside (the others watch it leave), then it comes
    // back up, bringing the people who are arriving in the city. While it travels nobody can use it.
    static final int IDLE = 0, COUNT = 1, DOWN = 2, UP = 3;
    static final int RIDE_DOWN = 100, RIDE_UP = 60, CAB = 2;   // ticks down and up; the cabin is the 5×5 inside the gate
    static int liftState;
    static long liftT;   // tick the state began (COUNT: the tick it leaves)
    /** Arrivals waiting deep in the shaft for the cabin, arrivals riding up, and what each is told when they step out. */
    static final java.util.Set<UUID> WAITING = new java.util.HashSet<>(), RISERS = new java.util.HashSet<>();
    static final Map<UUID, String> ARRIVE = new HashMap<>();
    /** Where each rider comes out (terminal key, 1 if it is the start); riders who did not choose go with whoever called it. */
    static final Map<UUID, long[]> DEST = new HashMap<>();
    static long[] liftDest;
    static Entity platform;

    static boolean inCage(ServerPlayer p) {
        double r = CAB + 0.5;
        return p.level().dimension() == Plots.WORLD && Math.abs(p.getX() - (CityPlan.CX + 0.5)) < r && Math.abs(p.getZ() - (CityPlan.CZ + 0.5)) < r
            && p.getY() > CityPlan.G + 0.8 && p.getY() < CityPlan.G + 3.5;
    }

    /** The lift's computer: first you choose where to come out. */
    static void callLift(ServerPlayer p) {
        if (!inCage(p)) { Fx.err(p, "ASCENSOR", "Entrá al ascensor para usar su PC."); return; }
        if (liftState >= DOWN) { Fx.err(p, "ASCENSOR", "Está en viaje: esperá a que vuelva."); return; }
        Computers.offerSpawns(p);
    }

    /** Destination chosen: the lift leaves in 5 seconds with everyone inside. */
    static void choose(ServerPlayer p, long key, boolean start) {
        long now = p.server.getTickCount();
        if (liftState >= DOWN) { Fx.err(p, "ASCENSOR", "Está en viaje: esperá a que vuelva."); return; }
        DEST.put(p.getUUID(), new long[]{key, start ? 1 : 0});
        if (liftState == IDLE) { liftState = COUNT; liftT = now + 100; liftDest = DEST.get(p.getUUID()); Fx.sound(p, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 0.9f, 0.7f); tell(p.server); }
        ServerLevel city = p.server.getLevel(Plots.WORLD);
        if (city != null) for (ServerPlayer t : city.players()) if (inCage(t)) Net.send(t, "liftCall", Map.of("ms", (liftT - now) * 50));
    }

    /** Everyone in the city knows what the lift is doing and when it is back. */
    static void tell(MinecraftServer s) {
        ServerLevel city = s.getLevel(Plots.WORLD);
        long now = s.getTickCount();
        int left = liftState == COUNT ? (int) (liftT - now) : liftState == DOWN ? RIDE_DOWN + RIDE_UP - (int) (now - liftT) : liftState == UP ? RIDE_UP - (int) (now - liftT) : 0;
        if (city != null) for (ServerPlayer t : city.players()) Net.send(t, "lift", Map.of("state", liftState, "ms", left * 50));
    }

    /** The cabin's blocks. Away: no floor inside and the gate shut. Home: the grate you stand on and the gate open. */
    static void cabin(ServerLevel l, boolean away) {
        BlockState bars = Blocks.IRON_BARS.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockState floor = Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);
        for (int pass = 0; pass < 2; pass++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int ring = Math.max(Math.abs(dx), Math.abs(dz));
            BlockPos at = new BlockPos(CityPlan.CX + dx, CityPlan.G, CityPlan.CZ + dz);
            if (ring <= CAB) { if (pass == 0) l.setBlock(at, away ? air : floor, 3); }
            else if (!(Math.abs(dx) == 3 && Math.abs(dz) == 3) && !(dx == 0 && dz == -3))   // not the corner posts, not the computer
                for (int y = 1; y <= 2; y++) l.setBlock(at.above(y), !away ? air : pass == 0 ? bars : net.minecraft.world.level.block.Block.updateFromNeighbourShapes(bars, l, at.above(y)), 3);
        }
        l.playSound(null, new BlockPos(CityPlan.CX, CityPlan.G + 1, CityPlan.CZ), away ? net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE : net.minecraft.sounds.SoundEvents.IRON_DOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.7f);
    }

    /** The cabin's floor while it travels: one flat block display that everybody sees going down and coming back. */
    static void platform(ServerLevel l, double top) {
        double x = CityPlan.CX + 0.5, z = CityPlan.CZ + 0.5;
        if (platform == null || platform.isRemoved()) {
            for (Entity e : l.getEntities(net.minecraft.world.entity.EntityType.BLOCK_DISPLAY, new net.minecraft.world.phys.AABB(x - 5, CityPlan.G - 95, z - 5, x + 5, CityPlan.G + 9, z + 5), e -> e.getTags().contains("network_lift"))) e.discard();
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag(), bs = new net.minecraft.nbt.CompoundTag(), tr = new net.minecraft.nbt.CompoundTag(), br = new net.minecraft.nbt.CompoundTag();
            t.putString("id", "minecraft:block_display");
            bs.putString("Name", "minecraft:polished_blackstone");
            t.put("block_state", bs);
            tr.put("translation", floats(-2.5f, 0, -2.5f)); tr.put("scale", floats(5, 0.19f, 5)); tr.put("left_rotation", floats(0, 0, 0, 1)); tr.put("right_rotation", floats(0, 0, 0, 1));
            t.put("transformation", tr);
            t.putInt("teleport_duration", 2);
            br.putInt("sky", 6); br.putInt("block", 12);
            t.put("brightness", br);
            net.minecraft.nbt.ListTag tags = new net.minecraft.nbt.ListTag();
            tags.add(net.minecraft.nbt.StringTag.valueOf("network_lift"));
            t.put("Tags", tags);
            platform = net.minecraft.world.entity.EntityType.loadEntityRecursive(t, l, e -> e);
            if (platform == null) return;
            platform.setPos(x, top - 0.19, z);
            l.addFreshEntity(platform);
        } else platform.setPos(x, top - 0.19, z);
        if (l.getGameTime() % 20 == 0)   // only one: copies left from before (saved with the world, or made again) are taken away
            for (Entity e : l.getEntities(net.minecraft.world.entity.EntityType.BLOCK_DISPLAY, new net.minecraft.world.phys.AABB(x - 8, l.getMinBuildHeight(), z - 8, x + 8, l.getMaxBuildHeight(), z + 8), e -> e.getTags().contains("network_lift") && e != platform)) e.discard();
    }

    /** Someone is coming into the city: they wait deep in the shaft, the cabin picks them up on its way back. */
    static void arriveLift(ServerPlayer p, String kind) {
        ServerLevel city = p.server.getLevel(Plots.WORLD);
        if (city == null) return;
        p.setNoGravity(true);
        p.teleportTo(city, CityPlan.CX + 0.5, CityPlan.G + 1 - 0.5 * RIDE_UP, CityPlan.CZ + 0.5, 0, 0);   // where the cabin starts up from: no jump when it picks you up (a long one and the game puts you back, again and again)
        p.setDeltaMovement(0, 0, 0);
        p.hurtMarked = true;
        WAITING.add(p.getUUID());
        ARRIVE.put(p.getUUID(), kind);
        Net.send(p, "pozoRise", Map.of("wait", true));
    }

    static void startDown(MinecraftServer s, ServerLevel city, long now) {
        List<ServerPlayer> riders = city.players().stream().filter(Lobby::inCage).filter(p -> !Computers.SUCKING.containsKey(p.getUUID())).toList();
        if (riders.isEmpty()) { liftState = IDLE; liftT = now; DEST.clear(); tell(s); return; }
        cabin(city, true);
        for (ServerPlayer p : riders) {
            DROP.put(p.getUUID(), 0);
            if (liftDest != null) DEST.putIfAbsent(p.getUUID(), liftDest);
            p.setNoGravity(true);
            Net.send(p, "pozoFall", Map.of());
        }
        city.playSound(null, new BlockPos(CityPlan.CX, CityPlan.G, CityPlan.CZ), net.minecraft.sounds.SoundEvents.PISTON_EXTEND, net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 0.5f);
        liftState = DOWN; liftT = now;
        tell(s);
    }

    static void startUp(MinecraftServer s, ServerLevel city, long now) {
        for (ServerPlayer p : city.players()) if (inCage(p)) {   // standing where the floor is about to open
            p.teleportTo(CityPlan.CX + 0.5, CityPlan.G + 1, CityPlan.CZ + 5.5);
            Fx.toast(p, Fx.RED, "ASCENSOR", "ESTÁ SUBIENDO|Dejá salir a los que llegan.");
        }
        if (liftState == IDLE) cabin(city, true);
        double top = CityPlan.G + 1 - 0.5 * RIDE_UP;
        int n = 0;
        for (UUID id : List.copyOf(WAITING)) {
            ServerPlayer p = s.getPlayerList().getPlayer(id);
            WAITING.remove(id);
            if (p == null || p.level() != city) { ARRIVE.remove(id); continue; }
            p.setNoGravity(true);
            p.teleportTo(city, CityPlan.CX + 0.5 + (n % 3 - 1) * 1.3, top, CityPlan.CZ + 0.5 + (n / 3 % 3 - 1) * 1.3, 0, 0);
            n++;
            RISERS.add(id);
            Net.send(p, "pozoRise", Map.of("wait", false));
        }
        city.playSound(null, new BlockPos(CityPlan.CX, CityPlan.G, CityPlan.CZ), net.minecraft.sounds.SoundEvents.PISTON_CONTRACT, net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 0.5f);
        liftState = UP; liftT = now;
        tell(s);
    }

    static void lift(MinecraftServer s, ServerLevel city, long now) {
        long t = now - liftT;
        if (now % 20 == 0) for (ServerPlayer p : city.players()) {   // anyone left down the shaft (a restart, a fall, a lost packet) waits for the cabin like the rest
            UUID id = p.getUUID();
            if (p.isSpectator() || p.getY() > CityPlan.G - 3 || Math.abs(p.getX() - CityPlan.CX - 0.5) > 4 || Math.abs(p.getZ() - CityPlan.CZ - 0.5) > 4) continue;
            if (WAITING.contains(id) || RISERS.contains(id) || DROP.containsKey(id) || ENTRY.contains(id)) continue;   // (on the entry menu you wait down there too: you go up only when you choose)
            p.setNoGravity(true);
            WAITING.add(id);
            ARRIVE.putIfAbsent(id, "city");
        }
        if (liftState == UP && !WAITING.isEmpty()) {   // the cabin is on its way up: whoever arrives now gets on it, nobody waits a whole trip
            double top = CityPlan.G + 1 - 0.5 * (RIDE_UP - t);
            int n = RISERS.size();
            for (UUID id : List.copyOf(WAITING)) {
                ServerPlayer p = s.getPlayerList().getPlayer(id);
                WAITING.remove(id);
                if (p == null || p.level() != city) { ARRIVE.remove(id); continue; }
                p.setNoGravity(true);
                p.teleportTo(city, CityPlan.CX + 0.5 + (n % 3 - 1) * 1.3, top, CityPlan.CZ + 0.5 + (n / 3 % 3 - 1) * 1.3, 0, 0);
                n++;
                RISERS.add(id);
                Net.send(p, "pozoRise", Map.of("wait", false));
            }
        }
        switch (liftState) {
            case IDLE -> { if (!WAITING.isEmpty()) startUp(s, city, now); }
            case COUNT -> { if (now >= liftT) startDown(s, city, now); }
            case DOWN -> {
                double top = CityPlan.G + 1 - 0.3 * t;
                platform(city, top);
                for (UUID id : List.copyOf(DROP.keySet())) {
                    ServerPlayer p = s.getPlayerList().getPlayer(id);
                    if (p == null || p.level() != city) { DROP.remove(id); continue; }
                    p.fallDistance = 0;
                    if (t % 2 == 0) { p.setDeltaMovement(0, -0.3, 0); p.hurtMarked = true; }
                    if (Math.abs(p.getY() - top) > 1.5) p.teleportTo(p.getX(), top, p.getZ());
                    if (t >= RIDE_DOWN) {
                        DROP.remove(id);
                        long[] d = DEST.remove(id);
                        Computers.travel(p, d == null ? 0 : d[0], d == null || d[1] == 1, true);
                    }
                }
                if (t >= RIDE_DOWN) { DEST.clear(); startUp(s, city, now); }
            }
            case UP -> {
                double top = CityPlan.G + 1 - 0.5 * (RIDE_UP - t);
                platform(city, top);
                for (UUID id : List.copyOf(RISERS)) {
                    ServerPlayer p = s.getPlayerList().getPlayer(id);
                    if (p == null || p.level() != city) { RISERS.remove(id); ARRIVE.remove(id); continue; }
                    p.fallDistance = 0;
                    if (t % 2 == 0) { p.setDeltaMovement(0, 0.5, 0); p.hurtMarked = true; }
                    if (Math.abs(p.getY() - top) > 1.5) p.teleportTo(p.getX(), top, p.getZ());
                }
                if (t >= RIDE_UP) {
                    cabin(city, false);
                    if (platform != null) { platform.discard(); platform = null; }
                    for (UUID id : RISERS) {
                        ServerPlayer p = s.getPlayerList().getPlayer(id);
                        if (p == null) continue;
                        p.setNoGravity(false);
                        p.setDeltaMovement(0, 0, 0);
                        p.hurtMarked = true;
                        p.teleportTo(p.getX(), CityPlan.G + 1.02, p.getZ());
                        Net.send(p, "arrive", Map.of("kind", ARRIVE.getOrDefault(id, "city")));
                    }
                    RISERS.clear(); ARRIVE.clear();
                    liftState = IDLE; liftT = now;
                    tell(s);
                }
            }
            default -> { }
        }
    }

    /** In NETWORK a punch only pushes: nobody gets hurt in the city or the rooms. */
    @SubscribeEvent
    public static void onPunch(net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer a) || !(e.getTarget() instanceof ServerPlayer v)) return;
        if (a.level().dimension() != Plots.WORLD && a.level().dimension() != WORLD) return;
        e.setCanceled(true);
        v.knockback(0.55, a.getX() - v.getX(), a.getZ() - v.getZ());
        v.hurtMarked = true;
        a.level().playSound(null, v.blockPosition(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_KNOCKBACK, net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1f);
    }

    /** The rooms and the intro field are not for building or breaking. */
    @SubscribeEvent
    public static void onBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) { if (e.getPlayer().level().dimension() == WORLD) e.setCanceled(true); }
    @SubscribeEvent
    public static void onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e) { if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == WORLD) e.setCanceled(true); }

    @SubscribeEvent
    public static void onFall(LivingFallEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        boolean safe = p.level().dimension() == WORLD || p.level().dimension() == Plots.WORLD && overPozo(p.getX(), p.getZ()) && p.getY() < CityPlan.G;
        if (safe) e.setDistance(0);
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

    /** Top lot owners, sent to everyone for the RANKINGS menu. */
    static void ranking(MinecraftServer s) {
        Plots d = Plots.get(s);
        String top = d.lots.values().stream().filter(u -> !d.clanOwners.containsKey(u) && !Plots.CITY.equals(u))
            .collect(Collectors.groupingBy(u -> u, Collectors.counting())).entrySet().stream()
            .sorted(Comparator.comparingLong(e -> -e.getValue())).limit(10)
            .map(e -> Plots.name(s, e.getKey()) + ":" + e.getValue()).collect(Collectors.joining(","));
        PacketDistributor.sendToAllPlayers(new NetworkMod.Ranking(top));
    }

    /** [E]: stairs are seats anywhere you're allowed; the room's computer opens the room screen, terminals their own. */
    static void interact(ServerPlayer p) {
        HitResult h = p.pick(5, 0, false);
        if (!(h instanceof BlockHitResult b)) return;
        BlockState st = p.level().getBlockState(b.getBlockPos());
        if (st.getBlock() instanceof StairBlock && Plots.access(p, p.level(), b.getBlockPos()) != Plots.Access.NONE) { Seats.sit(p, b.getBlockPos()); return; }
        if (st.getBlock() instanceof ComputerBlock) useComputer(p, b.getBlockPos());
        else if (st.getBlock() instanceof DoorBlock && p.level().dimension() == WORLD) Rooms.toCity(p);
    }

    static void useComputer(ServerPlayer p, BlockPos pos) {
        if (p.level().dimension() == WORLD) Rooms.pc(p); else if (p.level().dimension() == Plots.WORLD) callLift(p); else Computers.use(p, pos);
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) {
        MinecraftServer s = e.getServer();
        ServerLevel l = s.getLevel(WORLD);
        if (l == null) return;
        Lobby d = of(l);
        if (d.built < VERSION) {
            // the old lobby city stays on disk but nothing keeps its chunks loaded any more
            for (int cx = -13; cx <= 12; cx++) for (int cz = (6000 - 16) >> 4; cz <= (6000 + 48) >> 4; cz++) l.setChunkForced(cx, cz, false);
            for (int cx = -1; cx <= 0; cx++) for (int cz = (CityPlan.SHAFT_Z - 8) >> 4; cz <= (CityPlan.SHAFT_Z + 8) >> 4; cz++) l.setChunkForced(cx, cz, false);
            queue(l, CityPlan::buildShaft);
            queue(l, CityPlan::buildField);
            d.built = VERSION; d.setDirty();
        }
        ServerLevel city = s.getLevel(Plots.WORLD);
        if (city == null) return;
        Plots.migrate(s);
        if (d.center == 7) {   // 0.72.1: the lift goes down again: the glass tube comes off and the shaft is dug again; the towers and their flats are not touched
            wipeBox(city, CityPlan.CX - 5, CityPlan.CZ - 5, CityPlan.CX + 4, CityPlan.CZ + 4, CityPlan.G + 1, null);
            queue(city, CityPlan::buildLift);
            d.center = 8; d.setDirty();
        }
        if (d.center == 8) {   // 0.72.1: the PVP doors go; each hole is filled with its mirror across the centre (it is symmetric), the towers and flats not touched
            int cx = CityPlan.CX, cz = CityPlan.CZ, g = CityPlan.G;
            PENDING.add(() -> {
                BlockPos.MutableBlockPos a = new BlockPos.MutableBlockPos(), b = new BlockPos.MutableBlockPos();
                for (int dx = -21; dx <= -11; dx++) for (int dz = -31; dz <= -27; dz++) for (int y = g; y <= g + 9; y++)   // the square's door: from the south wall
                    city.setBlock(a.set(cx + dx, y, cz + dz), city.getBlockState(b.set(cx + dx, y, cz - 1 - dz)).mirror(net.minecraft.world.level.block.Mirror.LEFT_RIGHT), 2);
                for (int dx = 6; dx <= 9; dx++) for (int dz = -70; dz <= -26; dz++) for (int y = g; y <= g + 9; y++)   // the north corridor's east wall (the second door, its lights): from its west wall
                    city.setBlock(a.set(cx + dx, y, cz + dz), city.getBlockState(b.set(cx - 1 - dx, y, cz + dz)).mirror(net.minecraft.world.level.block.Mirror.FRONT_BACK), 2);
            });
            Social so = Social.get(s);   // the last built-in screen (PVP 2) is gone: the admin's added ones move down one
            if (CityPlan.SCREENS.isEmpty()) CityPlan.layout();
            int gone = CityPlan.BASE;
            Map<Integer, String> moved = new HashMap<>();
            so.screens.forEach((k, v) -> { if (k > gone) moved.put(k - 1, v); });
            so.screens.keySet().removeIf(k -> k >= gone);
            so.screens.putAll(moved);
            so.setDirty();
            d.center = 9; d.setDirty();
        }
        if (d.center == 9) {   // 0.73: the centre's lamps, low (only they are touched)
            if (CityPlan.SCREENS.isEmpty()) CityPlan.layout();
            List<int[]> lamps = new ArrayList<>(CityPlan.LAMPS);
            PENDING.add(() -> { for (int[] lp : lamps) {
                city.setBlock(new BlockPos(lp[0], CityPlan.G + 1, lp[2]), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), 2);
                city.setBlock(new BlockPos(lp[0], CityPlan.G + 2, lp[2]), Blocks.LANTERN.defaultBlockState(), 2);
                for (int y = 3; y <= 4; y++) city.setBlock(new BlockPos(lp[0], CityPlan.G + y, lp[2]), Blocks.AIR.defaultBlockState(), 2);
            } });
            d.center = 10; d.setDirty();
        }
        if (d.center == 10) {   // 0.73: the lift as it was before (bars, roof, signs): only it is built again
            wipeBox(city, CityPlan.CX - 5, CityPlan.CZ - 5, CityPlan.CX + 4, CityPlan.CZ + 4, CityPlan.G + 1, null);
            queue(city, CityPlan::buildLift);
            d.center = 11; d.setDirty();
        }
        if (d.center == 11) {   // 0.73: the corridors' walls symmetric: what was where it no longer goes comes off (the wall as it is just above), then the new
            PENDING.add(() -> {
                for (int w = 0; w < 4; w++) for (int uf : new int[]{-7, 6}) {
                    for (int v : new int[]{39, 52}) for (int y = CityPlan.G + 5; y <= CityPlan.G + 11; y++) city.setBlock(wayPos(w, uf, y, v), city.getBlockState(wayPos(w, uf, CityPlan.G + 12, v)), 2);
                    for (int v : new int[]{33, 46}) city.setBlock(wayPos(w, uf, CityPlan.G + 3, v), city.getBlockState(wayPos(w, uf, CityPlan.G + 4, v)), 2);
                    for (int v : new int[]{32, 44, 56}) for (int y = CityPlan.G + 4; y >= CityPlan.G + 1; y--) city.setBlock(wayPos(w, uf < 0 ? -4 : 3, y, v), Blocks.AIR.defaultBlockState(), 2);
                }
            });
            queue(city, CityPlan::buildWays);
            d.center = CENTER; d.setDirty();
        }
        if (d.center < CENTER) {
            Plots.prefill(city);
            // 0.70: the centre is cleared and built new. The top flat, if it is there, is its owner's: left as it is.
            boolean keepFlat = !city.getBlockState(new BlockPos(CityPlan.LIFT_X, CityPlan.FLAT_Y, CityPlan.LIFT_Z)).isAir();
            int[] flat = keepFlat ? new int[]{CityPlan.CX + 4, CityPlan.FLAT_Y - 2, CityPlan.CZ - 68, CityPlan.CX + 67, CityPlan.CZ - 25} : null;
            wipeBox(city, CityPlan.CX - 68, CityPlan.CZ - 68, CityPlan.CX + 67, CityPlan.CZ + 67, CityPlan.G, flat);
            queue(city, sink -> CityPlan.build(sink, keepFlat));
            Social so = Social.get(s);   // the admin's pictures stay on the giant screens and the ticker (0-7); the rest were on screens that are gone
            StringBuilder was = new StringBuilder();
            so.screens.forEach((k, v) -> { if (k >= 8) was.append(k).append('=').append(v).append('\n'); });
            if (was.length() > 0) so.cfg.put("screens069", was.toString());
            so.screens.keySet().removeIf(k -> k >= 8);
            if (d.center < 7) {   // 0.72: the towers are new and so are their flats: the ones sold are gone, their owners get back what they paid
                for (int i = 0; i < 12; i++) {
                    String o = so.cfg.getOrDefault("apt" + i, "");
                    if (!o.isEmpty()) so.cfg.merge("aptRefund" + o, Integer.toString(Apartments.oldPrice(i)), (a, b) -> Integer.toString(Integer.parseInt(a) + Integer.parseInt(b)));
                }
                so.cfg.keySet().removeIf(k -> k.matches("apt(F)?\\d+n?"));
            }
            so.cfg.keySet().removeIf(k -> k.startsWith("aptEmpty"));   // the flats not sold are emptied again once built
            so.setDirty();
            d.center = CENTER; d.ways = WAYS; d.setDirty();
        }
        for (int cx = -13; cx <= 12; cx++) city.setChunkForced(cx, (CAR_Z + 3) >> 4, true);   // the cars' street
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        for (int i = 0; i < 3 && !PENDING.isEmpty(); i++) {
            Runnable job = PENDING.poll();
            try { job.run(); } catch (Exception ex) { NetworkMod.LOG.error("build step failed, skipped", ex); }   // a bad build step must never take the server down
        }
        MinecraftServer s = e.getServer();
        long now = s.getTickCount();
        Rooms.tick(s);
        if (s.getLevel(WORLD) instanceof ServerLevel l && now % 20 == 3)
            for (ServerPlayer p : List.copyOf(l.players())) if (p.getY() < Rooms.Y - 30 && !FALLING.containsKey(p.getUUID())) send(p);   // fell out of the room somehow
        if (s.getLevel(Plots.WORLD) instanceof ServerLevel city) {
            lift(s, city, now);
            boolean cars = !"off".equals(Social.get(s).cfg.get("cars"));   // admin switch
            if (!cars && !TRAIN.isEmpty()) { TRAIN.forEach(Entity::discard); TRAIN.clear(); OFFSETS.clear(); CARS.clear(); }
            if (PENDING.isEmpty() && !city.players().isEmpty()) {
                TRAIN.removeIf(Entity::isRemoved);
                if (cars && TRAIN.isEmpty()) { OFFSETS.clear(); CARS.clear(); spawnTrain(city); }
                if (cars) moveTrain(now);
                if (now % 20 == 0) {   // rooftop aviation lights blink together
                    boolean on = now % 40 == 0;
                    BlockState lamp = b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, on);
                    for (int[] bp : CityPlan.BEACONS) { BlockPos pos = new BlockPos(bp[0], bp[1], bp[2]); if (city.isLoaded(pos)) city.setBlock(pos, lamp, 2); }
                }
            }
        }
        falling(s);
        if (now % 600 == 0) ranking(s);
        if (now % 1200 == 40) pollKick(s);
    }

    /** Joining: you fall slowly down the shaft while the logo fades in, then land in your room. */
    static final Map<UUID, Integer> FALLING = new HashMap<>();
    static void intro(ServerPlayer p) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null || !PENDING.isEmpty()) { entry(p); return; }
        p.setNoGravity(true);
        p.teleportTo(l, CityPlan.FIELD_X + 0.5, CityPlan.FIELD_Y + 1.05, CityPlan.FIELD_Z + 92.5, 0, 12);
        FALLING.put(p.getUUID(), 0);
    }
    /** The intro: you glide backwards over the dark field for 12.5 seconds, then you are home. */
    static void falling(MinecraftServer s) {
        FALLING.entrySet().removeIf(en -> {
            ServerPlayer p = s.getPlayerList().getPlayer(en.getKey());
            if (p == null || p.level().dimension() != WORLD) return true;
            int t = en.getValue() + 1;
            en.setValue(t);
            p.fallDistance = 0;
            p.setDeltaMovement(0, 0, -0.18 * Math.min(1, t / 30.0));
            p.hurtMarked = true;
            if (t > 250) { p.setNoGravity(false); entry(p); return true; }   // the intro ends on the menu, whether you have a house or not
            return false;
        });
    }

    static final java.util.Set<UUID> TO_ROOM = new java.util.HashSet<>();
    /** ESC · IR A MI HABITACIÓN: in EL POZO you die (what you carry stays there); in NETWORK what is not saved is gone. */
    static void quitToRoom(ServerPlayer p) {
        if (p.level().dimension() == WORLD) return;
        if (Loot.inPozo(p.level())) { TO_ROOM.add(p.getUUID()); p.kill(); return; }
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (Loot.has(inv.getItem(i), Loot.RISK)) inv.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
        p.setNoGravity(false);
        DROP.remove(p.getUUID());
        Rooms.send(p);
    }

    /** Dying anywhere brings you back to your room. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) { if (TO_ROOM.remove(p.getUUID())) { p.setNoGravity(false); Rooms.send(p); } else send(p); }
    }

    /** Marked when someone goes out of the game while in EL POZO. Not when the server stops or falls (a restart, a crash), nor in the first 30 s (taken out for an old modpack): nobody loses anything for that. */
    static final String LEFT = "network_left_pozo";

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.server.isRunning() && p.tickCount > 600 && Loot.inPozo(p.level()) && !Computers.SUCKING.containsKey(p.getUUID())) p.getPersistentData().putBoolean(LEFT, true);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getPersistentData().getBoolean(LEFT)) {   // you left EL POZO without a terminal (you went out of the game in it): what you carried from there is lost
            p.getPersistentData().remove(LEFT);
            var inv = p.getInventory();
            int n = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) if (Loot.has(inv.getItem(i), Loot.RISK)) { n += inv.getItem(i).getCount(); inv.setItem(i, net.minecraft.world.item.ItemStack.EMPTY); }
            if (n > 0) Fx.toast(p, Fx.RED, "EL EXTERIOR", "LO PERDISTE|Saliste sin pasar por una terminal: lo que traías de afuera quedó allá.");
        }
        if (e.getEntity() instanceof ServerPlayer p) { intro(p); ranking(p.server); PacketDistributor.sendToPlayer(p, new NetworkMod.Live(live)); }
    }

    /** Right-click: stairs are seats; in your room the door takes you to the city. */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        BlockState st = p.level().getBlockState(e.getPos());
        if (p.level().dimension() == WORLD && st.getBlock() instanceof DoorBlock) { e.setCanceled(true); Rooms.toCity(p); return; }
        if (p.getMainHandItem().isEmpty() && st.getBlock() instanceof StairBlock
            && Plots.access(p, p.level(), e.getPos()) != Plots.Access.NONE && Seats.sit(p, e.getPos())) e.setCanceled(true);
    }
}
