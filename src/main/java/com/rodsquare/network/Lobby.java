package com.rodsquare.network;

import java.util.Comparator;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Underground station lobby, built by code; every player spawns here on join. */
public final class Lobby extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "lobby"));
    static final ResourceLocation VT = ResourceLocation.fromNamespaceAndPath("network", "vt323");
    static final int Y = 64, VERSION = 2, L = 30, W = 10;
    static final int T_WORLD = -20, T_PLOTS = -10, T_PVP = 10;
    static final String TAG = "network", RANK = "network_rank";
    int built;

    static Lobby of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Lobby::new, (t, p) -> { Lobby d = new Lobby(); d.built = t.getInt("built"); return d; }, null), "network_lobby");
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("built", built); return t; }

    static void send(ServerPlayer p) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l != null) p.teleportTo(l, 0.5, Y + 1, -3.5, 0, 0);
    }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    static void build(ServerLevel l) {
        for (Entity e : l.getAllEntities()) if (e.getType() == EntityType.TEXT_DISPLAY) e.discard();
        BlockState tiles = Blocks.DEEPSLATE_TILES.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), glow = Blocks.OCHRE_FROGLIGHT.defaultBlockState(),
            black = Blocks.BLACK_CONCRETE.defaultBlockState();
        // shell: walls, ceiling with warm light strips, tunnel mouths at both ends
        for (int x = -L; x <= L; x++) for (int z = -W; z <= W; z++) for (int y = Y - 1; y <= Y + 9; y++) {
            boolean shell = Math.abs(x) == L || Math.abs(z) == W || y == Y - 1 || y == Y + 9;
            BlockState s = !shell ? air
                : y == Y + 9 && (z == -6 || z == 0) && x % 2 == 0 ? glow
                : Math.abs(x) == L && z >= 3 && z <= 9 && y <= Y + 4 ? black
                : y == Y + 9 ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : tiles;
            set(l, x, y, z, s);
        }
        for (int x = -L + 1; x < L; x++) {
            // platform: deepslate with a bone walkway, yellow tactile edge
            for (int z = -W + 1; z <= 2; z++)
                set(l, x, Y, z, z == 2 ? Blocks.YELLOW_CONCRETE.defaultBlockState() : z == -4 ? Blocks.CALCITE.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            for (int z = 3; z < W; z++) set(l, x, Y - 1, z, Blocks.GRAVEL.defaultBlockState());
            set(l, x, Y, 6, Blocks.RAIL.defaultBlockState());
            // arches on the far wall, like an old station
            if (Math.floorMod(x, 6) == 0) for (int y = Y; y <= Y + 4; y++) set(l, x, y, W, black);
        }
        // columns + benches facing the track
        for (int x = -24; x <= 24; x += 8) {
            for (int y = Y + 1; y <= Y + 8; y++) set(l, x, y, -1, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
            for (int dx = 2; dx <= 4; dx++) set(l, x + dx, Y + 1, 0, Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        }
        // backlit billboards on the back wall
        billboard(l, T_WORLD, "MUNDO", "SUPERVIVENCIA", 0xD8C8A8);
        billboard(l, T_PLOTS, "PARCELAS", "TU SALA DE ESTAR", 0xFFD23F);
        billboard(l, 0, "NETWORK", "RODSQUARE PRESENTA", 0xD8C8A8);
        billboard(l, T_PVP, "PVP", "ARENAS CERRADAS", 0xFF1F3D);
        billboard(l, 20, "KICK", "KICK.COM/RODSQUARE", 0x53FC18);
        for (int x : new int[]{T_WORLD, T_PLOTS, T_PVP}) set(l, x, Y + 1, -W + 2, Blocks.LODESTONE.defaultBlockState());
        label(l, 0.5, Y + 6.5, W - 0.6, "LOBBY // NETWORK", 0xD8C8A8, 3f);
        label(l, L - 0.8, Y + 4, -4.5, "TIENDA DE SKINS\n\nPRÓXIMAMENTE", 0xD8C8A8, 1.6f);
    }

    static void billboard(ServerLevel l, int cx, String title, String sub, int color) {
        for (int x = cx - 3; x <= cx + 3; x++) for (int y = Y + 2; y <= Y + 7; y++) {
            boolean edge = Math.abs(x - cx) == 3 || y == Y + 2 || y == Y + 7;
            set(l, x, y, -W, edge ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : Blocks.BLACK_CONCRETE.defaultBlockState());
        }
        label(l, cx + 0.5, Y + 4.6, -W + 0.6, title, color, 2.6f);
        label(l, cx + 0.5, Y + 3.3, -W + 0.6, sub, 0xD8C8A8, 1f);
    }

    static void label(ServerLevel l, double x, double y, double z, String text, int color, float scale) {
        label(l, x, y, z, text, color, scale, TAG);
    }

    static void label(ServerLevel l, double x, double y, double z, String text, int color, float scale, String tag) {
        CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:text_display");
        t.putString("text", Component.Serializer.toJson(Component.literal(text).withStyle(s -> s.withColor(color).withFont(VT)), l.registryAccess()));
        t.putInt("background", 0);
        t.putInt("line_width", 400);
        t.putString("billboard", "vertical");
        ListTag tags = new ListTag(); tags.add(StringTag.valueOf(tag)); t.put("Tags", tags);
        ListTag pos = new ListTag(); for (double v : new double[]{x, y, z}) pos.add(DoubleTag.valueOf(v)); t.put("Pos", pos);
        CompoundTag tr = new CompoundTag();
        ListTag sc = new ListTag(), zero = new ListTag(), q = new ListTag();
        for (int i = 0; i < 3; i++) { sc.add(FloatTag.valueOf(scale)); zero.add(FloatTag.valueOf(0)); }
        for (float f : new float[]{0, 0, 0, 1}) q.add(FloatTag.valueOf(f));
        tr.put("scale", sc); tr.put("translation", zero); tr.put("left_rotation", q.copy()); tr.put("right_rotation", q);
        t.put("transformation", tr);
        EntityType.loadEntityRecursive(t, l, e -> { l.addFreshEntity(e); return e; });
    }

    /** Live ranking on the left end wall: top deposited balances. */
    static void ranking(MinecraftServer s) {
        ServerLevel l = s.getLevel(WORLD);
        if (l == null) return;
        for (Entity e : l.getAllEntities()) if (e.getTags().contains(RANK)) e.discard();
        String top = Economy.get(s).balances.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue())).limit(5)
            .map(e -> Plots.name(s, e.getKey()) + "  ◆ " + e.getValue()).collect(Collectors.joining("\n"));
        label(l, -L + 0.8, Y + 4, -4.5, "RANKING // DIAMANTES\n\n" + (top.isEmpty() ? "SIN DEPÓSITOS TODAVÍA" : top), 0x00E5FF, 1.6f, RANK);
    }

    /** [E] or right click: terminal → travel, stair → sit. */
    static void interact(ServerPlayer p) {
        HitResult h = p.pick(5, 0, false);
        if (h instanceof BlockHitResult b) use(p, b.getBlockPos());
    }

    static boolean use(ServerPlayer p, BlockPos pos) {
        BlockState st = p.level().getBlockState(pos);
        if (st.is(Blocks.LODESTONE) && p.level().dimension() == WORLD) {
            switch (pos.getX()) {
                case T_WORLD -> Plots.handle(p, NetworkMod.GO_WORLD, "");
                case T_PLOTS -> Plots.handle(p, NetworkMod.GO_PLOT, "");
                default -> p.sendSystemMessage(Component.literal("§cPVP §f» Las arenas se están construyendo."));
            }
            return true;
        }
        return st.getBlock() instanceof StairBlock && Plots.access(p, p.level(), pos) != Plots.Access.NONE && Seats.sit(p, pos);
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) {
        ServerLevel l = e.getServer().getLevel(WORLD);
        if (l == null) return;
        Lobby d = of(l);
        if (d.built < VERSION) { build(l); d.built = VERSION; d.setDirty(); }
        ranking(e.getServer());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) { if (e.getServer().getTickCount() % 600 == 0) ranking(e.getServer()); }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) send(p); }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getEntity().getMainHandItem().isEmpty() && use(p, e.getPos())) e.setCanceled(true);
    }
}
