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
    static final int VERSION = 25, CENTER = 2;
    static final ArrayDeque<Runnable> PENDING = new ArrayDeque<>();
    int built, plotCity, center;

    static Lobby of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Lobby::new, (t, p) -> {
            Lobby d = new Lobby(); d.built = t.getInt("built"); d.plotCity = t.getInt("plotCity"); d.center = t.getInt("center"); return d;
        }, null), "network_lobby");
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("built", built); t.putInt("plotCity", plotCity); t.putInt("center", center); return t; }

    /** Home is your room. */
    /** Where you start: your parcel if you have one, your room if you do not. */
    static void send(ServerPlayer p) { p.setNoGravity(false); if (Plots.hasHome(p)) Plots.arrive(p, true); else Rooms.send(p); }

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

    /** Server tick when the lift leaves (-1: waiting at the top). */
    static long liftAt = -1;

    static boolean inCage(ServerPlayer p) {
        double r = CityPlan.POZO_R + 0.5;
        return p.level().dimension() == Plots.WORLD && Math.abs(p.getX() - (CityPlan.CX + 0.5)) < r && Math.abs(p.getZ() - (CityPlan.CZ + 0.5)) < r
            && p.getY() > CityPlan.G + 0.8 && p.getY() < CityPlan.G + 3.5;
    }

    /** Where each rider comes out (terminal key, 1 if it is the start); riders who did not choose go with whoever called the lift. */
    static final Map<UUID, long[]> DEST = new HashMap<>();
    static long[] liftDest;

    /** The lift's computer: first you choose where to come out. */
    static void callLift(ServerPlayer p) {
        if (!inCage(p)) { Fx.err(p, "ASCENSOR", "Entrá al ascensor para usar su PC."); return; }
        Computers.offerSpawns(p);
    }

    /** Destination chosen: the lift leaves in 5 seconds with everyone inside. */
    static void choose(ServerPlayer p, long key, boolean start) {
        long now = p.server.getTickCount();
        DEST.put(p.getUUID(), new long[]{key, start ? 1 : 0});
        if (liftAt < 0) { liftAt = now + 100; liftDest = DEST.get(p.getUUID()); Fx.sound(p, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 0.9f, 0.7f); }
        ServerLevel city = p.server.getLevel(Plots.WORLD);
        if (city != null) for (ServerPlayer t : city.players()) if (inCage(t)) Net.send(t, "liftCall", Map.of("ms", (liftAt - now) * 50));
    }

    /** The lift down to EL POZO: when it leaves, everyone in the cage goes down the shaft together, slow and steady,
     *  and five seconds later each one is riding up into EL POZO where they chose. */
    static void pozo(ServerPlayer p, long now) {
        UUID id = p.getUUID();
        Integer t = DROP.get(id);
        if (t == null) {
            if (liftAt < 0 || now < liftAt || !inCage(p) || Computers.SUCKING.containsKey(id)) return;
            DROP.put(id, 0);
            if (liftDest != null) DEST.putIfAbsent(id, liftDest);
            p.setNoGravity(true);
            p.teleportTo(CityPlan.CX + 0.5, CityPlan.G - 2.2, CityPlan.CZ + 0.5);
            Net.send(p, "pozoFall", Map.of());
            Fx.sound(p, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 0.5f);
            Fx.sound(p, net.minecraft.sounds.SoundEvents.PISTON_EXTEND, 0.7f, 0.5f);
            return;
        }
        if (!(overPozo(p.getX(), p.getZ()) && p.getY() < CityPlan.G - 0.5)) { DROP.remove(id); p.setNoGravity(false); return; }
        p.fallDistance = 0;
        DROP.put(id, t + 2);
        boolean bottom = p.getY() < CityPlan.G - CityPlan.POZO_DEPTH + 2.2;
        p.setDeltaMovement(0, bottom ? 0 : -0.3, 0);
        p.hurtMarked = true;
        if (t + 2 >= 100) {
            long[] d = DEST.remove(id);
            Computers.travel(p, d == null ? 0 : d[0], d == null || d[1] == 1, true);
        }
    }

    static void pvpDoor(ServerPlayer p, long now) {
        double dx = Math.abs(p.getX() - (CityPlan.PVP[0] + 0.5)), dz = CityPlan.PVP[1] + 0.5 - p.getZ();
        if (dx > 3.5 || dz < 0.2 || dz > 4 || p.getY() > CityPlan.G + 6) return;
        if (COOLDOWN.getOrDefault(p.getUUID(), 0L) > now) return;
        COOLDOWN.put(p.getUUID(), now + 60);
        Fx.err(p, "PVP", "Las arenas se están construyendo. Volvé pronto.");
        p.teleportTo(p.getX(), CityPlan.G + 1, CityPlan.PVP[1] + 3.5);
    }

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
        if (d.center < CENTER) {
            Plots.prefill(city);
            for (int cx = (CityPlan.CX - 70) >> 4; cx <= (CityPlan.CX + 70) >> 4; cx++) for (int cz = (CityPlan.CZ - 70) >> 4; cz <= (CityPlan.CZ + 70) >> 4; cz++) {
                int fcx = cx, fcz = cz;
                PENDING.add(() -> wipe(city, fcx, fcz, CityPlan.G));
            }
            queue(city, CityPlan::build);
            d.center = CENTER; d.setDirty();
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
            if (now % 2 == 0) for (ServerPlayer p : List.copyOf(city.players())) { pozo(p, now); pvpDoor(p, now); }
            if (liftAt >= 0 && now > liftAt + 4) liftAt = -1;   // it left: back at the top for the next ones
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
        if (l == null || !PENDING.isEmpty()) { send(p); return; }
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
            if (t > 250) { send(p); return true; }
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

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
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
