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
    static final int Y = 64, VERSION = 5, L = 50, W = 14, H = 14;
    static final int T_WORLD = -20, T_PLOTS = -10, T_PVP = 10;
    static final String TAG = "network", RANK = "network_rank";
    /** City pieces built a few per tick so startup never stalls. */
    static final java.util.ArrayDeque<Runnable> PENDING = new java.util.ArrayDeque<>();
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
        p.teleportTo(l, 0.5, Y + 1, -4.5, 180, 0);
    }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    static BlockState b(net.minecraft.world.level.block.Block blk) { return blk.defaultBlockState(); }

    /** Station hall (x ±L, z ±W, H tall): city window to the north, track to the south. */
    static void build(ServerLevel l) {
        for (int cx = -L >> 4; cx <= L >> 4; cx++) for (int cz = -W >> 4; cz <= W >> 4; cz++) l.setChunkForced(cx, cz, true);
        for (Entity e : l.getAllEntities()) if (e.getType() == EntityType.TEXT_DISPLAY) e.discard();
        BlockState air = b(Blocks.AIR), glow = b(Blocks.OCHRE_FROGLIGHT), black = b(Blocks.BLACK_CONCRETE), tiles = b(Blocks.DEEPSLATE_TILES);
        for (int x = -L; x <= L; x++) for (int z = -W; z <= W; z++) for (int y = Y - 1; y <= Y + H; y++) {
            boolean shell = Math.abs(x) == L || Math.abs(z) == W || y == Y - 1 || y == Y + H;
            BlockState st = !shell ? air
                : y == Y + H && (z == -9 || z == -1 || z == 7) && Math.floorMod(x, 2) == 0 ? glow
                : y == Y + H ? b(Blocks.DEEPSLATE_BRICKS)
                // the window: floor-to-ceiling glass with blackstone mullions every 5 blocks
                : z == -W && y > Y && y < Y + H && Math.abs(x) < L ? (Math.floorMod(x, 5) == 0 ? b(Blocks.POLISHED_BLACKSTONE) : b(Blocks.GLASS))
                : Math.abs(x) == L && z >= 7 && z < W && y <= Y + 5 ? black : tiles;
            set(l, x, y, z, st);
        }
        for (int x = -L + 1; x < L; x++) {
            for (int z = -W + 1; z <= 5; z++)
                set(l, x, Y, z, z == 5 ? b(Blocks.YELLOW_CONCRETE) : (z == -2 || z == -6) ? b(Blocks.CALCITE) : b(Blocks.POLISHED_DEEPSLATE));
            for (int z = 6; z < W; z++) set(l, x, Y - 1, z, b(Blocks.GRAVEL));
            set(l, x, Y, 10, b(Blocks.RAIL));
            if (Math.floorMod(x, 8) == 0) for (int y = Y; y <= Y + 6; y++) set(l, x, y, W, black);
        }
        for (int x = -40; x <= 40; x += 10) {
            for (int y = Y + 1; y < Y + H; y++) set(l, x, y, 1, b(Blocks.POLISHED_BLACKSTONE));
            for (int dx = 2; dx <= 6; dx++) if (Math.abs(x + dx) > 1) set(l, x + dx, Y + 1, -9, b(Blocks.DEEPSLATE_TILE_STAIRS).setValue(StairBlock.FACING, Direction.SOUTH));
        }
        // backlit billboards across the track (south wall), facing the platform
        billboard(l, -36, "MUNDO", "SUPERVIVENCIA", 0xD8C8A8);
        billboard(l, -18, "PARCELAS", "TU SALA DE ESTAR", 0xFFD23F);
        billboard(l, 0, "NETWORK", "RODSQUARE PRESENTA", 0xD8C8A8);
        billboard(l, 18, "PVP", "ARENAS CERRADAS", 0xFF1F3D);
        billboard(l, 36, "KICK", "KICK.COM/RODSQUARE", 0x53FC18);
        int[][] term = {{T_WORLD, 0xD8C8A8}, {T_PLOTS, 0xFFD23F}, {T_PVP, 0xFF1F3D}};
        String[] names = {"MUNDO", "PARCELAS", "PVP"};
        for (int i = 0; i < 3; i++) {
            set(l, term[i][0], Y + 1, -3, b(Blocks.LODESTONE));
            label(l, term[i][0] + 0.5, Y + 2.6, -2.5, names[i], term[i][1], 1.4f);
        }
        label(l, L - 0.8, Y + 6, -4.5, "TIENDA DE SKINS\n\nPRÓXIMAMENTE", 0xD8C8A8, 2f);
        city(l);
    }

    /** A huge night skyline seen through the window: hollow towers with lit windows. */
    static void city(ServerLevel l) {
        java.util.Random r = new java.util.Random(26);
        BlockState[] lit = {b(Blocks.OCHRE_FROGLIGHT), b(Blocks.SEA_LANTERN), b(Blocks.GLOWSTONE)};
        BlockState[] body = {b(Blocks.BLACK_CONCRETE), b(Blocks.GRAY_CONCRETE), b(Blocks.DEEPSLATE_TILES), b(Blocks.POLISHED_BLACKSTONE)};
        for (int x = -240; x <= 240; x++) { int fx = x; PENDING.add(() -> { for (int z = -300; z <= -W - 12; z++) set(l, fx, 0, z, b(Blocks.BLACK_CONCRETE)); }); }
        for (int gx = -240; gx <= 232; gx += 20) for (int gz = -300; gz <= -W - 22; gz += 20) {
            int w = 6 + r.nextInt(8), d = 6 + r.nextInt(8);
            int dist = -gz;
            int h = 20 + r.nextInt(40 + Math.min(dist, 140));
            BlockState wall = body[r.nextInt(body.length)], win = lit[r.nextInt(lit.length)];
            double litChance = 0.15 + r.nextDouble() * 0.3;
            long seed = r.nextLong(); boolean lamp = r.nextInt(4) == 0; int fgx = gx, fgz = gz;
            PENDING.add(() -> tower(l, fgx, fgz, w, d, h, wall, win, litChance, seed, lamp));
        }
    }

    static void tower(ServerLevel l, int gx, int gz, int w, int d, int h, BlockState wall, BlockState win, double litChance, long seed, boolean lamp) {
        java.util.Random r = new java.util.Random(seed);
        {
            for (int y = 1; y <= h; y++) for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) {
                boolean edge = i == 0 || j == 0 || i == w - 1 || j == d - 1;
                if (!edge && y != h) continue;
                boolean window = edge && y % 3 != 0 && i % 2 == 1 && j % 2 == 1 || edge && y % 3 != 0 && (i == 0 || i == w - 1) && j % 2 == 1 || edge && y % 3 != 0 && (j == 0 || j == d - 1) && i % 2 == 1;
                set(l, gx + i, y, gz + j, window && r.nextDouble() < litChance ? win : wall);
            }
            if (lamp) set(l, gx + w / 2, h + 1, gz + d / 2, b(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
        }
    }

    static void billboard(ServerLevel l, int cx, String title, String sub, int color) {
        for (int x = cx - 4; x <= cx + 4; x++) for (int y = Y + 4; y <= Y + 10; y++) {
            boolean edge = Math.abs(x - cx) == 4 || y == Y + 4 || y == Y + 10;
            set(l, x, y, W, edge ? b(Blocks.OCHRE_FROGLIGHT) : b(Blocks.BLACK_CONCRETE));
        }
        label(l, cx + 0.5, Y + 7.4, W - 0.6, title, color, 3f);
        label(l, cx + 0.5, Y + 5.6, W - 0.6, sub, 0xD8C8A8, 1.2f);
    }

    static void label(ServerLevel l, double x, double y, double z, String text, int color, float scale) {
        label(l, x, y, z, text, color, scale, TAG);
    }

    static void label(ServerLevel l, double x, double y, double z, String text, int color, float scale, String tag) {
        String json = Component.Serializer.toJson(Component.literal(text).withStyle(st -> st.withColor(color).withFont(VT)), l.registryAccess()).replace("\\", "\\\\").replace("'", "\\'");
        String cmd = String.format(java.util.Locale.ROOT,
            "summon minecraft:text_display %.2f %.2f %.2f {Tags:[\"%s\"],billboard:\"vertical\",background:0,line_width:400,text:'%s',transformation:{translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],scale:[%.2ff,%.2ff,%.2ff]}}",
            x, y, z, tag, json, scale, scale, scale);
        l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack().withLevel(l).withSuppressedOutput().withPermission(4), cmd);
    }

    /** Live ranking on the left end wall: top deposited balances. */
    static void ranking(MinecraftServer s) {
        ServerLevel l = s.getLevel(WORLD);
        if (l == null) return;
        for (Entity e : l.getAllEntities()) if (e.getTags().contains(RANK)) e.discard();
        String top = Economy.get(s).balances.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue())).limit(5)
            .map(e -> Plots.name(s, e.getKey()) + "  ◆ " + e.getValue()).collect(Collectors.joining("\n"));
        label(l, -L + 0.8, Y + 6, -4.5, "RANKING // DIAMANTES\n\n" + (top.isEmpty() ? "SIN DEPÓSITOS TODAVÍA" : top), 0x00E5FF, 1.6f, RANK);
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
                default -> Fx.err(p, "PVP", "Las arenas se están construyendo.");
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
    public static void onServerTick(ServerTickEvent.Post e) {
        for (int i = 0; i < 4 && !PENDING.isEmpty(); i++) PENDING.poll().run();
        // terminals breathe: a few slow particles rising, cheap and always visible
        if (e.getServer().getTickCount() % 10 == 0 && e.getServer().getLevel(WORLD) instanceof ServerLevel l && !l.players().isEmpty())
            for (int x : new int[]{T_WORLD, T_PLOTS, T_PVP})
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, x + 0.5, Y + 2.1, -2.5, 1, 0.15, 0.05, 0.15, 0.01);
        if (e.getServer().getTickCount() % 600 == 0) ranking(e.getServer());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) send(p); }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getEntity().getMainHandItem().isEmpty() && use(p, e.getPos())) e.setCanceled(true);
    }
}
