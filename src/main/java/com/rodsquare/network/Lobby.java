package com.rodsquare.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Underground station lobby: built once by code, everyone spawns here on join. */
public final class Lobby extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "lobby"));
    static final int Y = 64, VERSION = 1;
    // terminals: x position -> route
    static final int T_WORLD = -8, T_PLOTS = 0, T_PVP = 8;
    int built;

    static Lobby of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Lobby::new, (t, p) -> { Lobby d = new Lobby(); d.built = t.getInt("built"); return d; }, null), "network_lobby");
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("built", built); return t; }

    static void send(ServerPlayer p) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l != null) p.teleportTo(l, 0.5, Y + 1, 0.5, 180, 0);
    }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    static void build(ServerLevel l) {
        BlockState wall = Blocks.DEEPSLATE_TILES.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int x = -22; x <= 22; x++) for (int z = -8; z <= 8; z++) for (int y = Y - 1; y <= Y + 7; y++) {
            boolean shell = x == -22 || x == 22 || z == -8 || z == 8 || y == Y - 1 || y == Y + 7;
            BlockState st = !shell ? air
                : y == Y + 7 && (z == -3 || z == 3) && x % 3 == 0 ? Blocks.OCHRE_FROGLIGHT.defaultBlockState()
                : (x == -22 || x == 22) && z >= 3 && z <= 7 && y <= Y + 3 ? Blocks.BLACK_CONCRETE.defaultBlockState()
                : y == Y + 7 ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : wall;
            set(l, x, y, z, st);
        }
        for (int x = -21; x <= 21; x++) {
            for (int z = -7; z <= 2; z++) set(l, x, Y, z, z == 2 ? Blocks.YELLOW_CONCRETE.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            for (int z = 3; z <= 7; z++) set(l, x, Y - 1, z, Blocks.GRAVEL.defaultBlockState());
            set(l, x, Y, 5, Blocks.RAIL.defaultBlockState());
        }
        terminal(l, T_WORLD, "MUNDO", 0xD8C8A8);
        terminal(l, T_PLOTS, "PARCELAS", 0xFFD23F);
        terminal(l, T_PVP, "PVP", 0xFF1F3D);
        label(l, 0.5, Y + 5.2, -7.4, "RODSQUARE PRESENTA: NETWORK", 0xD8C8A8, 2.2f);
    }

    static void terminal(ServerLevel l, int x, String name, int color) {
        set(l, x, Y + 1, -6, Blocks.LODESTONE.defaultBlockState());
        set(l, x, Y + 3, -7, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
        label(l, x + 0.5, Y + 2.3, -6.4, name, color, 1.6f);
    }

    static void label(ServerLevel l, double x, double y, double z, String text, int color, float scale) {
        Display.TextDisplay d = EntityType.TEXT_DISPLAY.create(l);
        if (d == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("text", Component.Serializer.toJson(Component.literal(text).withStyle(s -> s.withColor(color).withFont(ResourceLocation.fromNamespaceAndPath("network", "vt323"))), l.registryAccess()));
        t.putInt("background", 0xC0070707);
        CompoundTag tr = new CompoundTag();
        net.minecraft.nbt.ListTag sc = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 3; i++) sc.add(net.minecraft.nbt.FloatTag.valueOf(scale));
        tr.put("scale", sc);
        net.minecraft.nbt.ListTag zero = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 3; i++) zero.add(net.minecraft.nbt.FloatTag.valueOf(0));
        tr.put("translation", zero);
        net.minecraft.nbt.ListTag q = new net.minecraft.nbt.ListTag();
        for (float f : new float[]{0, 0, 0, 1}) q.add(net.minecraft.nbt.FloatTag.valueOf(f));
        tr.put("left_rotation", q.copy());
        tr.put("right_rotation", q);
        t.put("transformation", tr);
        d.load(withPos(t, x, y, z));
        l.addFreshEntity(d);
    }

    static CompoundTag withPos(CompoundTag t, double x, double y, double z) {
        net.minecraft.nbt.ListTag p = new net.minecraft.nbt.ListTag();
        for (double v : new double[]{x, y, z}) p.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        t.put("Pos", p);
        t.putString("id", "minecraft:text_display");
        return t;
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) {
        ServerLevel l = e.getServer().getLevel(WORLD);
        if (l == null) return;
        Lobby d = of(l);
        if (d.built < VERSION) { build(l); d.built = VERSION; d.setDirty(); }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) send(p); }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.level().dimension() != WORLD || !p.level().getBlockState(e.getPos()).is(Blocks.LODESTONE)) return;
        e.setCanceled(true);
        switch (e.getPos().getX()) {
            case T_WORLD -> Plots.handle(p, NetworkMod.GO_WORLD);
            case T_PLOTS -> Plots.handle(p, NetworkMod.GO_PLOT);
            default -> p.sendSystemMessage(Component.literal("§cPVP §f» Las arenas se están construyendo."));
        }
    }
}
