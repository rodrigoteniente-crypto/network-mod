package com.rodsquare.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

public final class Plots extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "parcelas"));
    static final int SIZE = 32, ROAD = 5, CELL = SIZE + ROAD, ROW = 100, GROUND = -60;

    final Map<UUID, Integer> owners = new HashMap<>();
    int next = 0;

    static Plots get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Plots::new, Plots::load, null), "network_plots");
    }

    static Plots load(CompoundTag t, HolderLookup.Provider p) {
        Plots d = new Plots();
        d.next = t.getInt("next");
        CompoundTag o = t.getCompound("owners");
        for (String k : o.getAllKeys()) d.owners.put(UUID.fromString(k), o.getInt(k));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        CompoundTag o = new CompoundTag();
        owners.forEach((k, v) -> o.putInt(k.toString(), v));
        t.put("owners", o);
        t.putInt("next", next);
        return t;
    }

    static int x0(int n) { return (n % ROW) * CELL; }
    static int z0(int n) { return (n / ROW) * CELL; }

    static void handle(ServerPlayer p, int action) {
        ServerLevel plots = p.server.getLevel(WORLD);
        if (action == NetworkMod.GO_SPAWN || plots == null) { Lobby.send(p); return; }
        if (action == NetworkMod.GO_WORLD) {
            ServerLevel ow = p.server.overworld();
            BlockPos s = ow.getSharedSpawnPos();
            p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, p.getYRot(), p.getXRot());
            return;
        }
        Plots d = get(plots);
        Integer n = d.owners.get(p.getUUID());
        if (n == null) {
            n = d.next++;
            d.owners.put(p.getUUID(), n);
            d.setDirty();
            border(plots, n);
            p.sendSystemMessage(Component.literal("§cNETWORK §f» Tu parcela #" + (n + 1) + " es tuya. Solo vos podés construir acá."));
        }
        p.teleportTo(plots, x0(n) + SIZE / 2 + 0.5, GROUND + 1, z0(n) + SIZE / 2 + 0.5, p.getYRot(), p.getXRot());
    }

    static void border(ServerLevel l, int n) {
        int x = x0(n), z = z0(n);
        for (int i = -1; i <= SIZE; i++) {
            for (BlockPos b : new BlockPos[]{new BlockPos(x + i, GROUND, z - 1), new BlockPos(x + i, GROUND, z + SIZE), new BlockPos(x - 1, GROUND, z + i), new BlockPos(x + SIZE, GROUND, z + i)})
                l.setBlock(b, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        }
    }

    /** True if the player may modify this position. */
    static boolean allowed(Player pl, LevelAccessor la, BlockPos pos) {
        if (!(la instanceof ServerLevel l) || pl == null || pl.hasPermissions(2)) return true;
        if (l.dimension() == Lobby.WORLD) return false;
        if (l.dimension() != WORLD) return true;
        Integer n = get(l).owners.get(pl.getUUID());
        return n != null && pos.getX() >= x0(n) && pos.getX() < x0(n) + SIZE && pos.getZ() >= z0(n) && pos.getZ() < z0(n) + SIZE;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) { if (!allowed(e.getPlayer(), e.getLevel(), e.getPos())) e.setCanceled(true); }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) { if (e.getEntity() instanceof Player pl && !allowed(pl, e.getLevel(), e.getPos())) e.setCanceled(true); }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) { if (!allowed(e.getEntity(), e.getLevel(), e.getPos())) e.setCanceled(true); }

    /** No hostile mobs in the plots world (also removes ones already saved there). */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy && (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD)) e.setCanceled(true);
    }
}
