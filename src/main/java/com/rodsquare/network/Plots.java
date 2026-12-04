package com.rodsquare.network;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Social plots: one per player, host + limited guest list, private by default. */
public final class Plots extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "parcelas"));
    static final int SIZE = 32, ROAD = 5, CELL = SIZE + ROAD, ROW = 100, GROUND = -60;
    static final int BASE_GUESTS = 5, MAX_GUESTS = 20, UPGRADE_STEP = 5, UPGRADE_PRICE = 16;

    final Map<UUID, Integer> owners = new HashMap<>();
    final Map<UUID, Set<UUID>> guests = new HashMap<>();
    final Map<UUID, Integer> limits = new HashMap<>();
    int next = 0;

    static Plots get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Plots::new, Plots::load, null), "network_plots");
    }

    static Plots load(CompoundTag t, HolderLookup.Provider p) {
        Plots d = new Plots();
        d.next = t.getInt("next");
        CompoundTag o = t.getCompound("owners"), g = t.getCompound("guests"), l = t.getCompound("limits");
        for (String k : o.getAllKeys()) d.owners.put(UUID.fromString(k), o.getInt(k));
        for (String k : l.getAllKeys()) d.limits.put(UUID.fromString(k), l.getInt(k));
        for (String k : g.getAllKeys()) {
            Set<UUID> s = new HashSet<>();
            for (Tag e : g.getList(k, Tag.TAG_STRING)) s.add(UUID.fromString(e.getAsString()));
            d.guests.put(UUID.fromString(k), s);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        CompoundTag o = new CompoundTag(), g = new CompoundTag(), l = new CompoundTag();
        owners.forEach((k, v) -> o.putInt(k.toString(), v));
        limits.forEach((k, v) -> l.putInt(k.toString(), v));
        guests.forEach((k, v) -> { ListTag lt = new ListTag(); v.forEach(u -> lt.add(StringTag.valueOf(u.toString()))); g.put(k.toString(), lt); });
        t.put("owners", o); t.put("guests", g); t.put("limits", l); t.putInt("next", next);
        return t;
    }

    static int x0(int n) { return (n % ROW) * CELL; }
    static int z0(int n) { return (n / ROW) * CELL; }
    int limit(UUID host) { return limits.getOrDefault(host, BASE_GUESTS); }
    Set<UUID> guestsOf(UUID host) { return guests.computeIfAbsent(host, k -> new HashSet<>()); }

    /** Host whose plot contains this position, if any. */
    Optional<UUID> hostAt(BlockPos pos) {
        int cx = Math.floorDiv(pos.getX(), CELL), cz = Math.floorDiv(pos.getZ(), CELL);
        if (Math.floorMod(pos.getX(), CELL) >= SIZE || Math.floorMod(pos.getZ(), CELL) >= SIZE || cx < 0 || cx >= ROW || cz < 0) return Optional.empty();
        int n = cz * ROW + cx;
        return owners.entrySet().stream().filter(e -> e.getValue() == n).map(Map.Entry::getKey).findFirst();
    }

    static String name(MinecraftServer s, UUID u) {
        return s.getProfileCache() == null ? "?" : s.getProfileCache().get(u).map(gp -> gp.getName()).orElse("?");
    }

    static void tp(ServerPlayer p, int n) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l != null) Fx.travel(p);
        if (l != null) p.teleportTo(l, x0(n) + SIZE / 2 + 0.5, GROUND + 1, z0(n) + SIZE / 2 + 0.5, p.getYRot(), p.getXRot());
    }

    static void msg(ServerPlayer p, String s) { Fx.toast(p, Fx.YELLOW, "PARCELAS", s); }
    static void no(ServerPlayer p, String s) { Fx.err(p, "PARCELAS", s); }

    static void handle(ServerPlayer p, int action, String arg) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        switch (action) {
            case NetworkMod.GO_SPAWN -> Lobby.send(p);
            case NetworkMod.GO_WORLD -> {
                ServerLevel ow = s.overworld();
                BlockPos sp = ow.getSharedSpawnPos();
                Fx.travel(p);
                p.teleportTo(ow, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, p.getYRot(), p.getXRot());
            }
            case NetworkMod.GO_PLOT -> {
                Integer n = d.owners.get(p.getUUID());
                if (n == null) {
                    n = d.next++;
                    d.owners.put(p.getUUID(), n);
                    d.setDirty();
                    border(s.getLevel(WORLD), n);
                    Fx.burst(p, net.minecraft.core.particles.ParticleTypes.WAX_ON, 30);
                    msg(p, "Tu parcela #" + (n + 1) + " es tuya. Invitá hasta " + BASE_GUESTS + " personas desde el menú.");
                }
                tp(p, n);
            }
            case NetworkMod.INVITE -> {
                ServerPlayer t = s.getPlayerList().getPlayerByName(arg);
                if (!d.owners.containsKey(p.getUUID())) { no(p, "Primero reclamá tu parcela."); return; }
                if (t == null || t == p) { no(p, "Ese jugador no está conectado."); return; }
                Set<UUID> g = d.guestsOf(p.getUUID());
                if (g.size() >= d.limit(p.getUUID())) { no(p, "Llegaste al límite de invitados (" + d.limit(p.getUUID()) + "). Ampliala desde el menú."); return; }
                g.add(t.getUUID()); d.setDirty();
                msg(p, t.getGameProfile().getName() + " ahora puede entrar a tu parcela.");
                msg(t, p.getGameProfile().getName() + " te invitó a su parcela. Entrá desde N → PARCELAS.");
            }
            case NetworkMod.UNINVITE -> {
                d.guestsOf(p.getUUID()).removeIf(u -> name(s, u).equalsIgnoreCase(arg)); d.setDirty();
                msg(p, arg + " ya no está invitado.");
            }
            case NetworkMod.VISIT -> d.owners.entrySet().stream()
                .filter(e -> name(s, e.getKey()).equalsIgnoreCase(arg) && d.guestsOf(e.getKey()).contains(p.getUUID()))
                .findFirst().ifPresentOrElse(e -> tp(p, e.getValue()), () -> no(p, "No tenés invitación a esa parcela."));
            case NetworkMod.UPGRADE -> {
                int lim = d.limit(p.getUUID());
                if (lim >= MAX_GUESTS) { no(p, "Tu parcela ya tiene el máximo de invitados."); return; }
                if (!Economy.change(p, -UPGRADE_PRICE, "mejora-invitados")) { no(p, "Necesitás " + UPGRADE_PRICE + " diamantes depositados."); return; }
                d.limits.put(p.getUUID(), lim + UPGRADE_STEP); d.setDirty();
                msg(p, "Ahora podés invitar hasta " + (lim + UPGRADE_STEP) + " personas.");
            }
            default -> { }
        }
        sync(p);
    }

    static void border(ServerLevel l, int n) {
        if (l == null) return;
        int x = x0(n), z = z0(n);
        for (int i = -1; i <= SIZE; i++)
            for (BlockPos b : new BlockPos[]{new BlockPos(x + i, GROUND, z - 1), new BlockPos(x + i, GROUND, z + SIZE), new BlockPos(x - 1, GROUND, z + i), new BlockPos(x + SIZE, GROUND, z + i)})
                l.setBlock(b, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
    }

    /** Sends HUD/menu state: plot under the player and their own guest lists. */
    static void sync(ServerPlayer p) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        String my = d.guestsOf(p.getUUID()).stream().map(u -> name(s, u)).collect(Collectors.joining(","));
        String to = d.guests.entrySet().stream().filter(e -> e.getValue().contains(p.getUUID())).map(e -> name(s, e.getKey())).collect(Collectors.joining(","));
        NetworkMod.PlotInfo info = NetworkMod.PlotInfo.NONE;
        if (p.level().dimension() == WORLD) {
            Optional<UUID> h = d.hostAt(p.blockPosition());
            if (h.isPresent()) info = new NetworkMod.PlotInfo(name(s, h.get()), d.guestsOf(h.get()).size(), d.limit(h.get()), my, to);
        }
        if (info.host().isEmpty()) info = new NetworkMod.PlotInfo("", 0, d.limit(p.getUUID()), my, to);
        PacketDistributor.sendToPlayer(p, info);
    }

    enum Access { NONE, GUEST, OWNER }

    static Access access(Player pl, LevelAccessor la, BlockPos pos) {
        if (!(la instanceof ServerLevel l) || pl.hasPermissions(2)) return Access.OWNER;
        if (l.dimension() == Lobby.WORLD) return Access.GUEST;
        if (l.dimension() != WORLD) return Access.OWNER;
        Plots d = get(l.getServer());
        Optional<UUID> h = d.hostAt(pos);
        if (h.isEmpty()) return Access.NONE;
        if (h.get().equals(pl.getUUID())) return Access.OWNER;
        return d.guestsOf(h.get()).contains(pl.getUUID()) ? Access.GUEST : Access.NONE;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) { if (access(e.getPlayer(), e.getLevel(), e.getPos()) != Access.OWNER) e.setCanceled(true); }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) { if (e.getEntity() instanceof Player pl && access(pl, e.getLevel(), e.getPos()) != Access.OWNER) e.setCanceled(true); }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        Access a = access(e.getEntity(), e.getLevel(), e.getPos());
        if (a == Access.OWNER) return;
        BlockState st = e.getLevel().getBlockState(e.getPos());
        boolean social = st.getBlock() instanceof StairBlock || st.getBlock() instanceof DoorBlock || st.getBlock() instanceof ButtonBlock || st.is(Blocks.LODESTONE);
        if (a == Access.NONE || !social) e.setCanceled(true);
    }

    /** Private plots: strangers standing inside are moved to the road; HUD info refreshes every second. */
    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (p.level().dimension() == WORLD && access(p, p.level(), p.blockPosition()) == Access.NONE) {
            int x = Math.floorDiv(p.getBlockX(), CELL) * CELL - 2;
            p.teleportTo(x + 0.5, GROUND + 1, p.getZ());
            no(p, "Esa parcela es privada.");
        }
        sync(p);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy && (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD)) e.setCanceled(true);
    }
}
