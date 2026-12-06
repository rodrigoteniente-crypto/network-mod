package com.rodsquare.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The city: one flat world where it is always night. Every parcel is a 16x16 lot in 4x4-lot city blocks with streets;
 * the four blocks in the middle are the centre (alley, giant screens, the pozo) and are not for sale.
 * Your first lot costs 5 diamonds and you choose where its build square goes; upgrades grow the square, then add lots.
 * A clan can own one parcel together: every member builds there and any member can pay to upgrade it.
 * Host + limited guest list, private by default.
 */
public final class Plots extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "ciudad"));
    /** The first parcel world (0.15–0.24): kept on disk, read once to give diamonds back when the city restarted. */
    static final ResourceKey<Level> OLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "parcelas"));
    static final int LOT = 16, PER = 4, ROAD = 8, CELL = PER * LOT + ROAD, OX = 0, OZ = CityPlan.OZ, GROUND = CityPlan.G;
    static final int HOME_PRICE = 10, LOT_PRICE = 16;
    static final int BASE_GUESTS = 5, MAX_GUESTS = 20, UPGRADE_STEP = 5, UPGRADE_PRICE = 16;
    /** City blocks drawn on the parcel map and built at start: -R..R around the centre. */
    static final int R = 3;

    final Map<Long, UUID> lots = new HashMap<>();
    final Map<UUID, Long> homes = new HashMap<>();
    final Set<Long> builtBlocks = new HashSet<>();
    int streets;
    final Map<UUID, Set<UUID>> guests = new HashMap<>();
    final Map<UUID, Integer> limits = new HashMap<>();
    /** House level per owner (upgrades), and the numbered pre-built houses of the old town: lot -> house number. */
    final Map<UUID, Integer> level = new HashMap<>();
    final Map<Long, Integer> houses = new HashMap<>();
    /** Where the owner put the build square inside the home lot: centre x * 16 + z, in lot blocks. */
    final Map<UUID, Integer> spot = new HashMap<>();
    /** Clan parcels: the owner id of the parcel -> the clan's id in Social. */
    final Map<UUID, String> clanOwners = new HashMap<>();
    /** Diamonds owed to players from the old parcel world, paid on their next login. */
    final Map<UUID, Integer> refund = new HashMap<>();
    boolean migrated;
    static final UUID CITY = UUID.nameUUIDFromBytes("network-city".getBytes());
    static final int MAX_LEVEL = 8;

    int level(UUID u) { return level.getOrDefault(u, 0); }
    /** Exponential: 10, 20, 40, 80 ... secured diamonds. */
    static int levelCost(int lvl) { return 10 << lvl; }
    /** Levels 1-4 grow the house's square (8 → 16 blocks); from level 5 each level adds a neighbouring lot. */
    int maxLots(UUID u) { return 1 + Math.max(0, level(u) - 4); }

    /** Side of the buildable square on lot k: the home lot starts at 8×8 and grows 2 per level; extra lots are whole. */
    int area(UUID owner, long k) {
        Long home = homes.get(owner);
        return home != null && home == k ? areaFor(level(owner)) : areaFor(lotLevel.getOrDefault(k, 1));
    }
    /** Levels of the extra lots (1 = 10×10 … 4 = the whole 16×16). Lots bought before this existed are whole. */
    final Map<Long, Integer> lotLevel = new HashMap<>();

    static int areaFor(int level) { return Math.min(LOT, 8 + 2 * level); }

    /** The build square on lot k: {x offset, z offset, side} inside the lot, around the spot the owner chose. */
    int[] square(UUID owner, long k) {
        int a = area(owner, k);
        if (a >= LOT) return new int[]{0, 0, LOT};
        Long hm = homes.get(owner);
        int s = hm != null && hm == k ? spot.getOrDefault(owner, 8 * 16 + 8) : 8 * 16 + 8, cx = s / 16, cz = s % 16;
        return new int[]{Math.max(0, Math.min(LOT - a, cx - a / 2)), Math.max(0, Math.min(LOT - a, cz - a / 2)), a};
    }

    boolean inArea(UUID owner, long k, BlockPos pos) {
        int[] q = square(owner, k);
        int lx = pos.getX() - lotX(ki(k)) - q[0], lz = pos.getZ() - lotZ(kj(k)) - q[1];
        return lx >= 0 && lx < q[2] && lz >= 0 && lz < q[2];
    }

    static long key(int i, int j) { return ((long) i << 32) | (j & 0xFFFFFFFFL); }
    static int ki(long k) { return (int) (k >> 32); }
    static int kj(long k) { return (int) k; }

    /** The four city blocks around the pozo. */
    static boolean centralBlock(int bi, int bj) { return (bi == -1 || bi == 0) && (bj == -1 || bj == 0); }
    static boolean central(long k) { return centralBlock(Math.floorDiv(ki(k), PER), Math.floorDiv(kj(k), PER)); }

    static Plots get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Plots::new, Plots::load, null), "network_city");
    }

    static Plots old(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Plots::new, Plots::load, null), "network_plots");
    }

    static Plots load(CompoundTag t, HolderLookup.Provider p) {
        Plots d = new Plots();
        CompoundTag lt = t.getCompound("lots"), h = t.getCompound("homes"), g = t.getCompound("guests"), l = t.getCompound("limits");
        for (String k : lt.getAllKeys()) d.lots.put(Long.parseLong(k), lt.getUUID(k));
        for (String k : h.getAllKeys()) d.homes.put(UUID.fromString(k), h.getLong(k));
        for (long b : t.getLongArray("built")) d.builtBlocks.add(b);
        d.streets = t.getInt("streets");
        CompoundTag ll = t.getCompound("lotLevel");
        for (String k2 : ll.getAllKeys()) d.lotLevel.put(Long.parseLong(k2), ll.getInt(k2));
        if (!t.contains("lotLevel")) for (var en : d.lots.entrySet()) if (!Long.valueOf(en.getKey()).equals(d.homes.get(en.getValue()))) d.lotLevel.put(en.getKey(), 4);
        AS_PLAYER.clear();
        for (net.minecraft.nbt.Tag e : t.getList("asPlayer", net.minecraft.nbt.Tag.TAG_STRING)) AS_PLAYER.add(UUID.fromString(e.getAsString()));
        for (String k : l.getAllKeys()) d.limits.put(UUID.fromString(k), l.getInt(k));
        CompoundTag lv = t.getCompound("level"), hs = t.getCompound("houses"), sp = t.getCompound("spot"), co = t.getCompound("clanOwners"), rf = t.getCompound("refund");
        for (String k : lv.getAllKeys()) d.level.put(UUID.fromString(k), lv.getInt(k));
        for (String k : hs.getAllKeys()) d.houses.put(Long.parseLong(k), hs.getInt(k));
        for (String k : sp.getAllKeys()) d.spot.put(UUID.fromString(k), sp.getInt(k));
        for (String k : co.getAllKeys()) d.clanOwners.put(UUID.fromString(k), co.getString(k));
        for (String k : rf.getAllKeys()) d.refund.put(UUID.fromString(k), rf.getInt(k));
        d.migrated = t.getBoolean("migrated");
        for (String k : g.getAllKeys()) {
            Set<UUID> s = new HashSet<>();
            for (Tag e : g.getList(k, Tag.TAG_STRING)) s.add(UUID.fromString(e.getAsString()));
            d.guests.put(UUID.fromString(k), s);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        CompoundTag lt = new CompoundTag(), h = new CompoundTag(), g = new CompoundTag(), l = new CompoundTag();
        lots.forEach((k, v) -> lt.putUUID(Long.toString(k), v));
        homes.forEach((k, v) -> h.putLong(k.toString(), v));
        limits.forEach((k, v) -> l.putInt(k.toString(), v));
        guests.forEach((k, v) -> { ListTag gl = new ListTag(); v.forEach(u -> gl.add(StringTag.valueOf(u.toString()))); g.put(k.toString(), gl); });
        t.put("lots", lt); t.put("homes", h); t.put("guests", g); t.put("limits", l);
        CompoundTag lv = new CompoundTag(), hs = new CompoundTag(), sp = new CompoundTag(), co = new CompoundTag(), rf = new CompoundTag();
        level.forEach((k, v) -> lv.putInt(k.toString(), v));
        houses.forEach((k, v) -> hs.putInt(Long.toString(k), v));
        spot.forEach((k, v) -> sp.putInt(k.toString(), v));
        clanOwners.forEach((k, v) -> co.putString(k.toString(), v));
        refund.forEach((k, v) -> rf.putInt(k.toString(), v));
        t.put("level", lv); t.put("houses", hs); t.put("spot", sp); t.put("clanOwners", co); t.put("refund", rf);
        t.putBoolean("migrated", migrated);
        t.putLongArray("built", builtBlocks.stream().mapToLong(Long::longValue).toArray());
        t.putInt("streets", streets);
        CompoundTag ll = new CompoundTag();
        lotLevel.forEach((k2, v) -> ll.putInt(Long.toString(k2), v));
        t.put("lotLevel", ll);
        net.minecraft.nbt.ListTag ap = new net.minecraft.nbt.ListTag();
        AS_PLAYER.forEach(u -> ap.add(net.minecraft.nbt.StringTag.valueOf(u.toString())));
        t.put("asPlayer", ap);   // admins playing as players stay that way across restarts
        return t;
    }

    static int lotX(int i) { return OX + Math.floorDiv(i, PER) * CELL + Math.floorMod(i, PER) * LOT; }
    static int lotZ(int j) { return OZ + Math.floorDiv(j, PER) * CELL + Math.floorMod(j, PER) * LOT; }

    /** Lot index along one axis, or null on a street. */
    static Integer lotIndex(int w, int origin) {
        int r = w - origin, off = Math.floorMod(r, CELL);
        return off >= PER * LOT ? null : Math.floorDiv(r, CELL) * PER + off / LOT;
    }

    static Long lotAt(BlockPos pos) {
        Integer i = lotIndex(pos.getX(), OX), j = lotIndex(pos.getZ(), OZ);
        return i == null || j == null ? null : key(i, j);
    }

    int limit(UUID host) { return Math.max(limits.getOrDefault(host, BASE_GUESTS), BASE_GUESTS + 2 * level(host)); }
    Set<UUID> guestsOf(UUID host) { return guests.computeIfAbsent(host, k -> new HashSet<>()); }
    int lotsOf(UUID u) { return (int) lots.values().stream().filter(u::equals).count(); }

    Optional<UUID> hostAt(BlockPos pos) { Long k = lotAt(pos); return k == null ? Optional.empty() : Optional.ofNullable(lots.get(k)); }

    boolean touches(UUID u, long k) {
        int i = ki(k), j = kj(k);
        for (long n : new long[]{key(i + 1, j), key(i - 1, j), key(i, j + 1), key(i, j - 1)}) if (u.equals(lots.get(n))) return true;
        return false;
    }

    // ------------------------------------------------------------------ clans

    static UUID clanId(String id) { return UUID.nameUUIDFromBytes(("network-clan:" + id).getBytes()); }

    /** The parcel owner id of the player's clan, or null when they have no clan. */
    static UUID clanOf(MinecraftServer s, UUID player) { String id = Social.get(s).memberOf.get(player); return id == null ? null : clanId(id); }

    /** The player builds on this owner's lots: it's them or their clan. */
    static boolean owns(MinecraftServer s, UUID player, UUID owner) { return owner != null && (owner.equals(player) || owner.equals(clanOf(s, player))); }

    String ownerName(MinecraftServer s, UUID u) {
        String clan = clanOwners.get(u);
        if (clan != null) { Social.Clan c = Social.get(s).clans.get(clan); return "CLAN " + (c == null ? "?" : c.name); }
        return name(s, u);
    }

    int ownerColor(MinecraftServer s, UUID u) {
        String clan = clanOwners.get(u);
        Social.Clan c = clan == null ? null : Social.get(s).clans.get(clan);
        return c == null ? 0 : c.color;
    }

    static String name(MinecraftServer s, UUID u) {
        return s.getProfileCache() == null ? "?" : s.getProfileCache().get(u).map(gp -> gp.getName()).orElse("?");
    }

    // ------------------------------------------------------------------ moving around

    /** Teleports to the middle of the build square of the owner's lot k. */
    static void tp(ServerPlayer p, UUID owner, long k) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return;
        Plots d = get(p.server);
        d.ensureBuilt(l, k);
        int[] q = d.square(owner, k);
        Fx.travel(p);
        p.teleportTo(l, lotX(ki(k)) + q[0] + q[2] / 2.0 + 0.5, GROUND + 1, lotZ(kj(k)) + q[1] + q[2] / 2.0 + 0.5, p.getYRot(), p.getXRot());
    }

    /** Into the city: from the room you come up the metro stairs in the alley; back from the pozo you land at home. */
    static void arrive(ServerPlayer p, boolean back) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return;
        Plots d = get(p.server);
        Long home = d.homes.get(p.getUUID());
        UUID owner = p.getUUID();
        if (home == null) { UUID c = clanOf(p.server, p.getUUID()); if (c != null && d.homes.containsKey(c)) { home = d.homes.get(c); owner = c; } }
        if (back && home != null) {
            tp(p, owner, home);
            Net.send(p, "arrive", Map.of("kind", "home"));
        } else {
            Fx.travel(p);   // you come up in the lift, with whoever else is arriving
            Lobby.arriveLift(p, back ? "back" : "city");
        }
        p.fallDistance = 0;
        sync(p);
        lotMap(p);
    }

    static void msg(ServerPlayer p, String s) { Fx.toast(p, Fx.YELLOW, "TU CASA", s); }
    static void no(ServerPlayer p, String s) { Fx.err(p, "TU CASA", s); }

    /** Takes n diamonds from the inventory, all or nothing. */
    /** Admins who chose to play as a new player: they pay and follow the rules like everyone, until they press MODO ADMIN. */
    static final Set<UUID> AS_PLAYER = new HashSet<>();
    static boolean FAKES;
    static boolean staff(ServerPlayer p) { return p.hasPermissions(2) && !AS_PLAYER.contains(p.getUUID()); }

    /** ADMIN · EMPEZAR DE CERO: your parcels (and your clan's, if you were its only member) go back to the city empty,
     *  your clan, room, inventory and tutorial are gone, and you join again as a new player. */
    static void wipe(ServerPlayer p) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID me = p.getUUID();
        Set<UUID> owners = new HashSet<>(Set.of(me));
        Social so = Social.get(s);
        String cid = so.memberOf.get(me);
        if (cid != null && so.clans.get(cid) != null && so.clans.get(cid).members.size() <= 1) owners.add(clanId(cid));
        ServerLevel l = s.getLevel(WORLD);
        for (var it = d.lots.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            if (!owners.contains(en.getValue())) continue;
            long k = en.getKey();
            it.remove();
            if (l != null) {
                int x = lotX(ki(k)), z = lotZ(kj(k));
                for (int a = 0; a < LOT; a++) for (int c = 0; c < LOT; c++) for (int y = GROUND + 1; y < GROUND + 120; y++) {
                    BlockPos bp = new BlockPos(x + a, y, z + c);
                    if (!l.getBlockState(bp).isAir()) { l.removeBlockEntity(bp); l.setBlock(bp, Blocks.AIR.defaultBlockState(), 2 | 16); }
                }
                floor(l, k, false);
            }
        }
        for (UUID o : owners) { d.homes.remove(o); d.level.remove(o); d.spot.remove(o); d.guests.remove(o); d.limits.remove(o); d.clanOwners.remove(o); }
        d.setDirty();
        if (cid != null) Social.msg(p, "clanLeave", new com.google.gson.JsonObject());
        Rooms r = Rooms.get(s);
        r.frames.remove(me); r.built.remove(me); r.notebook.remove(me); r.parcel.remove(me); r.setDirty();
        p.getInventory().clearContent();
        p.experienceLevel = 0; p.experienceProgress = 0;
        AS_PLAYER.add(me);
        Net.send(p, "fresh", Map.of());
        refreshAll(s);
        Lobby.intro(p);
    }

    static boolean pay(ServerPlayer p, int n) {
        if (p.getInventory().countItem(Items.DIAMOND) < n) return false;
        p.getInventory().clearOrCountMatchingItems(st -> st.is(Items.DIAMOND), n, p.inventoryMenu.getCraftSlots());
        return true;
    }

    static void handle(ServerPlayer p, int action, String arg) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        switch (action) {
            case NetworkMod.GO_SPAWN -> Rooms.send(p);
            case NetworkMod.GO_WORLD -> Computers.offerSpawns(p);
            case NetworkMod.GO_PLOT -> {
                Long k = d.homes.get(p.getUUID());
                if (k == null) { arrive(p, false); msg(p, "Abrí el mapa [M] y elegí dónde va tu casa: " + HOME_PRICE + " diamantes."); return; }
                tp(p, p.getUUID(), k);
            }
            case NetworkMod.BUY_LOT -> {   // standing on the lot: the square goes where you stand
                Long k = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;
                if (k == null) { no(p, "Parate adentro de un lote, o comprá desde el mapa [M]."); return; }
                buy(p, k, p.getBlockX() - lotX(ki(k)), p.getBlockZ() - lotZ(kj(k)), false);
            }
            case NetworkMod.INVITE -> {
                ServerPlayer t = s.getPlayerList().getPlayerByName(arg);
                if (!d.homes.containsKey(p.getUUID())) { no(p, "Primero comprá tu parcela."); return; }
                if (t == null || t == p) { no(p, "Ese jugador no está conectado."); return; }
                Set<UUID> g = d.guestsOf(p.getUUID());
                if (g.size() >= d.limit(p.getUUID())) { no(p, "Llegaste al límite de invitados (" + d.limit(p.getUUID()) + ")."); return; }
                g.add(t.getUUID()); d.setDirty();
                msg(p, t.getGameProfile().getName() + " ahora puede entrar a tu parcela.");
                msg(t, p.getGameProfile().getName() + " te invitó a su parcela. Entrá desde N → MI CASA.");
            }
            case NetworkMod.UNINVITE -> {
                d.guestsOf(p.getUUID()).removeIf(u -> name(s, u).equalsIgnoreCase(arg)); d.setDirty();
                msg(p, arg + " ya no está invitado.");
            }
            case NetworkMod.VISIT -> d.homes.entrySet().stream()
                .filter(e -> name(s, e.getKey()).equalsIgnoreCase(arg) && d.guestsOf(e.getKey()).contains(p.getUUID()))
                .findFirst().ifPresentOrElse(e -> tp(p, e.getKey(), e.getValue()), () -> no(p, "No tenés invitación a esa parcela."));
            case NetworkMod.UPGRADE -> levelUp(p, false);
            default -> { }
        }
        sync(p);
    }

    /**
     * Buys lot k. With no home yet (yours, or your clan's when forClan) it becomes the home and its build square is
     * centred near (sx, sz), lot blocks; with a home it must touch your lots and fit your level.
     */
    static void buy(ServerPlayer p, long k, int sx, int sz, boolean forClan) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        ServerLevel l = s.getLevel(WORLD);
        if (l == null) return;
        if (central(k)) { no(p, "Ese lote es del centro de la ciudad: no se vende."); return; }
        UUID buyer = p.getUUID();
        if (forClan) {
            buyer = clanOf(s, p.getUUID());
            if (buyer == null) { no(p, "No estás en un clan."); return; }
        }
        boolean home = d.homes.containsKey(buyer);
        UUID owner = d.lots.get(k);
        d.ensureBuilt(l, k);
        if (!home) {   // the first lot: any free one, it becomes the house
            if (owner != null) { no(p, "Ese lote ya tiene dueño. Elegí uno libre en el mapa [M]."); return; }
            if (!(!forClan && Rooms.takeParcel(p)) && !pay(p, HOME_PRICE)) { no(p, "Tu parcela cuesta " + HOME_PRICE + " diamantes. Tenés " + p.getInventory().countItem(Items.DIAMOND) + ": te faltan " + (HOME_PRICE - p.getInventory().countItem(Items.DIAMOND)) + ". Salen de EL POZO."); return; }
            d.lots.put(k, buyer); d.homes.put(buyer, k);
            d.spot.put(buyer, Math.max(0, Math.min(15, sx)) * 16 + Math.max(0, Math.min(15, sz)));
            if (forClan) d.clanOwners.put(buyer, Social.get(s).memberOf.get(p.getUUID()));
            d.setDirty();
            floor(l, k, true);
            Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 1.1f);
            msg(p, forClan ? "¡Parcela del clan! Todos los del clan construyen adentro del cuadrado." : "¡Es tuya! Construí adentro del cuadrado amarillo; mejorala para que crezca.");
            Net.send(p, "claimed", Map.of("house", 0, "i", ki(k), "j", kj(k)));
            if (forClan) {
                Social.Clan c = Social.get(s).clanOf(p.getUUID());
                if (c != null) for (UUID m : c.members) { ServerPlayer t = s.getPlayerList().getPlayer(m); if (t != null && t != p) Fx.toast(t, c.color, "CLAN · PARCELA", p.getGameProfile().getName() + " compró la parcela del clan|Construí con ellos: M → mapa."); }
            }
            refreshAll(s);
            return;
        }
        if (owner != null && owns(s, p.getUUID(), owner)) { no(p, "Ese lote ya es tuyo."); return; }
        if (!d.touches(buyer, k)) { no(p, "Para crecer, el lote tiene que estar pegado a tu parcela."); return; }
        if (CITY.equals(owner) || owner != null && d.clanOwners.containsKey(owner)) { no(p, "Ese lote no se vende."); return; }
        if (d.lotsOf(buyer) >= d.maxLots(buyer)) { no(p, "Tu casa nivel " + d.level(buyer) + " permite " + d.maxLots(buyer) + (d.maxLots(buyer) == 1 ? " lote" : " lotes") + ". Mejorala para crecer."); return; }
        if (!pay(p, LOT_PRICE)) { no(p, "Sumar un lote cuesta " + LOT_PRICE + " diamantes."); return; }
        if (owner != null) {   // a neighbour: their whole build moves to a free lot nearby
            d.relocate(l, k, owner);
            ServerPlayer o = s.getPlayerList().getPlayer(owner);
            if (o != null) Fx.toast(o, Fx.YELLOW, "TU CASA", p.getGameProfile().getName() + " agrandó su casa: la tuya se mudó entera a un lote vecino. Mirala en el mapa [M].");
            msg(p, "Le hiciste lugar: la casa de " + name(s, owner) + " se mudó a otro lote.");
        }
        d.lots.put(k, buyer); d.setDirty();
        floor(l, k, true);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 1.1f);
        msg(p, "Tu terreno creció: ya tenés " + d.lotsOf(buyer) + " lotes.");
        refreshAll(s);
    }

    /** Somebody's parcel changed: everyone in the city gets fresh outlines (and the map, if it's open). */
    static void refreshAll(MinecraftServer s) {
        ServerLevel l = s.getLevel(WORLD);
        for (ServerPlayer o : s.getPlayerList().getPlayers()) { sync(o); if (l != null && o.level() == l) lotMap(o); Net.send(o, "cityDirty", Map.of()); }
    }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    /** Every lot is lawn; owned or not, the outlines are drawn by the client. */
    static void floor(ServerLevel l, long k, boolean owned) {
        if (l == null) return;
        int x = lotX(ki(k)), z = lotZ(kj(k));
        for (int a = 0; a < LOT; a++) for (int c = 0; c < LOT; c++) {
            int h = CityPlan.hash(x + a, 3, z + c);   // empty lots are dark waste ground; yours gets its lawn
            set(l, x + a, GROUND, z + c, (owned ? Blocks.GRASS_BLOCK : h % 6 == 0 ? Blocks.TUFF : h % 9 == 0 ? Blocks.DEEPSLATE : Blocks.COARSE_DIRT).defaultBlockState());
        }
        BlockPos at = new BlockPos(x + LOT / 2, GROUND + 1, z + 1);
        if (!owned) sign(l, at, 0, net.minecraft.world.item.DyeColor.YELLOW, "EN VENTA", "", "MAPA [M]", "doble click");
        else if (l.getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.SignBlock) set(l, at.getX(), at.getY(), at.getZ(), Blocks.AIR.defaultBlockState());
    }

    /** A standing sign with glowing text. */
    static void sign(ServerLevel l, BlockPos at, int rot, net.minecraft.world.item.DyeColor color, String... lines) {
        l.setBlock(at, Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(net.minecraft.world.level.block.StandingSignBlock.ROTATION, rot), 2);
        if (l.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.SignBlockEntity be) be.updateText(t -> {
            net.minecraft.world.level.block.entity.SignText s = t;
            for (int i = 0; i < lines.length && i < 4; i++) s = s.setMessage(i, net.minecraft.network.chat.Component.literal(lines[i]));
            return s.setColor(color).setHasGlowingText(true);
        }, true);
    }

    /** Every chest, barrel and other container on your lots. */
    static void containers(ServerPlayer p, java.util.function.Consumer<net.minecraft.world.Container> each) {
        Plots d = get(p.server);
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return;
        java.util.Set<BlockPos> seen = new HashSet<>();
        for (var en : d.lots.entrySet()) {
            if (!en.getValue().equals(p.getUUID())) continue;
            int x = lotX(ki(en.getKey())), z = lotZ(kj(en.getKey()));
            for (int cx = x >> 4; cx <= (x + LOT - 1) >> 4; cx++) for (int cz = z >> 4; cz <= (z + LOT - 1) >> 4; cz++)
                for (var be : l.getChunk(cx, cz).getBlockEntities().entrySet()) {
                    BlockPos bp = be.getKey();
                    if (bp.getX() < x || bp.getX() >= x + LOT || bp.getZ() < z || bp.getZ() >= z + LOT || !seen.add(bp) || !(be.getValue() instanceof net.minecraft.world.Container c)) continue;
                    each.accept(c);
                }
        }
    }

    /** How many items sit in the containers on your lots. */
    static int stored(ServerPlayer p) {
        int[] n = {0};
        containers(p, c -> { for (int i = 0; i < c.getContainerSize(); i++) n[0] += c.getItem(i).getCount(); });
        return n[0];
    }

    /** The same, added up by item for the PC's inventory tab: [[item id, count], ...], the most first. */
    static List<Object> chest(ServerPlayer p) {
        Map<String, Integer> sum = new HashMap<>();
        containers(p, c -> {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (!st.isEmpty()) sum.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), st.getCount(), Integer::sum);
            }
        });
        List<Object> out = new ArrayList<>();
        sum.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(52).forEach(e -> out.add(List.of(e.getKey(), e.getValue())));
        return out;
    }

    /** The home lot as blocks, for the turning model on the PC: a palette of block-state ids, and for each block that
     *  shows its position and palette index in base 36 (3 + 2 characters). */
    static Map<String, Object> houseModel(ServerPlayer p) {
        Plots d = get(p.server);
        ServerLevel l = p.server.getLevel(WORLD);
        Long home = d.homes.get(p.getUUID());
        if (l == null || home == null) return Map.of();
        int x0 = lotX(ki(home)), z0 = lotZ(kj(home)), n = 0, top = 0;
        List<Integer> palette = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), nb = new BlockPos.MutableBlockPos();
        for (int y = 0; y <= 40 && n < 3200; y++) for (int a = 0; a < LOT; a++) for (int c = 0; c < LOT; c++) {
            at.set(x0 + a, GROUND + y, z0 + c);
            BlockState st = l.getBlockState(at);
            if (st.isAir() || st.getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE) continue;
            boolean hidden = y > 0;   // buried on all six sides: nobody would see it
            for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) { nb.setWithOffset(at, dir); if (!l.getBlockState(nb).isSolidRender(l, nb)) { hidden = false; break; } }
            if (hidden || y == 0 && l.getBlockState(nb.setWithOffset(at, net.minecraft.core.Direction.UP)).isSolidRender(l, nb)) continue;
            int id = net.minecraft.world.level.block.Block.getId(st), pi = palette.indexOf(id);
            if (pi < 0) { pi = palette.size(); palette.add(id); }
            sb.append(pad(Integer.toString(a + c * 16 + y * 256, 36), 3)).append(pad(Integer.toString(pi, 36), 2));
            n++;
            top = Math.max(top, y);
        }
        return Map.of("palette", palette, "blocks", sb.toString(), "top", top);
    }
    static String pad(String s, int n) { return "0".repeat(Math.max(0, n - s.length())) + s; }

    static boolean hasHome(ServerPlayer p) {
        Plots d = get(p.server);
        if (d.homes.containsKey(p.getUUID())) return true;
        UUID c = clanOf(p.server, p.getUUID());
        return c != null && d.homes.containsKey(c);
    }

    /** Nearest free lot to `from`, preferring one that touches the owner's other lots. */
    long freeNear(long from, UUID owner) {
        int i0 = ki(from), j0 = kj(from);
        Long any = null;
        for (int r = 1; r < 40; r++) for (int i = i0 - r; i <= i0 + r; i++) for (int j = j0 - r; j <= j0 + r; j++) {
            if (Math.max(Math.abs(i - i0), Math.abs(j - j0)) != r) continue;
            long k = key(i, j);
            if (lots.containsKey(k) || central(k)) continue;
            if (touches(owner, k)) return k;
            if (any == null) any = k;
            if (r > 2 && any != null) return any;
        }
        return any;
    }

    /** Moves everything built on lot `from` (blocks, chest contents, entities) to a free lot; returns where it went. */
    long relocate(ServerLevel l, long from, UUID owner) {
        long to = freeNear(from, owner);
        ensureBuilt(l, to);
        int fx = lotX(ki(from)), fz = lotZ(kj(from)), tx = lotX(ki(to)), tz = lotZ(kj(to));
        var reg = l.registryAccess();
        BlockPos.MutableBlockPos a = new BlockPos.MutableBlockPos(), b = new BlockPos.MutableBlockPos();
        for (int y = GROUND - 8; y <= GROUND + 100; y++) for (int dx = 0; dx < LOT; dx++) for (int dz = 0; dz < LOT; dz++) {
            a.set(fx + dx, y, fz + dz); b.set(tx + dx, y, tz + dz);
            BlockState st = l.getBlockState(a);
            l.setBlock(b, st, 2 | 16);
            var be = l.getBlockEntity(a);
            if (be != null) {
                var tag = be.saveWithFullMetadata(reg);
                var nb = l.getBlockEntity(b);
                if (nb != null) { nb.loadWithComponents(tag, reg); nb.setChanged(); }
            }
        }
        for (var e : l.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(fx, GROUND - 8, fz, fx + LOT, GROUND + 101, fz + LOT), en -> !(en instanceof Player)))
            e.teleportTo(e.getX() + tx - fx, e.getY(), e.getZ() + tz - fz);
        for (int y = GROUND + 100; y >= GROUND - 8; y--) for (int dx = 0; dx < LOT; dx++) for (int dz = 0; dz < LOT; dz++) {
            a.set(fx + dx, y, fz + dz);
            var be = l.getBlockEntity(a);
            if (be != null) net.minecraft.world.Clearable.tryClear(be);   // empty containers first so nothing drops
            l.setBlock(a, y == GROUND ? Blocks.GRASS_BLOCK.defaultBlockState() : y < GROUND ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        lots.put(to, owner);
        if (Long.valueOf(from).equals(homes.get(owner))) homes.put(owner, to);
        setDirty();
        return to;
    }

    /** Next house level: secured diamonds only, cost doubles every level, and one secured expedition per level. Anywhere in NETWORK. */
    static void levelUp(ServerPlayer p, boolean clan) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID u = clan ? clanOf(s, p.getUUID()) : p.getUUID();
        if (u == null) { no(p, "No estás en un clan."); return; }
        if (!d.homes.containsKey(u)) { no(p, clan ? "Tu clan todavía no tiene parcela." : "Primero comprá tu parcela en el mapa [M]."); return; }
        if (Loot.inPozo(p.level())) { no(p, "Mejorá desde NETWORK: tu habitación o la ciudad."); return; }
        Long here = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;
        if (here != null && u.equals(d.lots.get(here)) && !here.equals(d.homes.get(u))) {   // standing on one of your extra lots: that lot grows
            int ll = d.lotLevel.getOrDefault(here, 1);
            if (ll >= 4) { no(p, "Este lote ya está completo (16×16)."); return; }
            int c = levelCost(ll);
            if (!Loot.paySafe(p, c)) { no(p, "Agrandar este lote cuesta " + c + " diamantes guardados. Tenés " + Loot.safeDiamonds(p) + ": te faltan " + (c - Loot.safeDiamonds(p)) + "."); return; }
            d.lotLevel.put(here, ll + 1);
            d.setDirty();
            Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 0.8f);
            Fx.toast(p, Fx.YELLOW, "LOTE AGRANDADO", "Ahora mide " + areaFor(ll + 1) + "×" + areaFor(ll + 1) + ".");
            refreshAll(s);
            return;
        }
        int lvl = d.level(u);
        if (lvl >= MAX_LEVEL) { no(p, "Esa casa ya está al máximo. Para agrandar un lote vecino, parate en él."); return; }
        int exp = Loot.get(s).of(p.getUUID())[0];
        if (false && exp < lvl + 1) { no(p, "Nivel " + (lvl + 1) + " pide " + (lvl + 1) + (lvl == 0 ? " viaje" : " viajes") + " guardados. Llevás " + exp + "."); return; }
        int cost = levelCost(lvl);
        if (!Loot.paySafe(p, cost)) { no(p, "Nivel " + (lvl + 1) + " cuesta " + cost + " diamantes guardados. Tenés " + Loot.safeDiamonds(p) + ": te faltan " + (cost - Loot.safeDiamonds(p)) + "."); return; }
        d.level.put(u, lvl + 1);
        d.setDirty();
        long home = d.homes.get(u);
        int from = areaFor(lvl), to = areaFor(lvl + 1);
        // the border of the house's square grows outward: sparks along the new edge for everyone around
        ServerLevel l = s.getLevel(WORLD);
        if (l != null) {
            int[] q = d.square(u, home);
            int x0 = lotX(ki(home)) + q[0], z0 = lotZ(kj(home)) + q[1];
            for (int t = 0; t < q[2]; t++) for (int[] c : new int[][]{{t, 0}, {t, q[2] - 1}, {0, t}, {q[2] - 1, t}})
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.WAX_ON, x0 + c[0] + 0.5, GROUND + 1.2, z0 + c[1] + 0.5, 3, 0.2, 0.3, 0.2, 0.02);
        }
        if (p.level() == l) Fx.burst(p, net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING, 60);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 0.8f);
        Net.send(p, "grow", Map.of("i", ki(home), "j", kj(home), "from", from, "to", to, "level", lvl + 1));
        String what = to > from ? "Ahora mide " + to + "×" + to + "." : "Ya podés sumar " + (d.maxLots(u) - 1) + (d.maxLots(u) == 2 ? " lote vecino." : " lotes vecinos.");
        Fx.toast(p, Fx.YELLOW, (clan ? "CASA DEL CLAN" : "CASA MEJORADA") + " · NIVEL " + (lvl + 1), what + "|" + (lvl + 1 < MAX_LEVEL ? "Próximo nivel: " + levelCost(lvl + 1) + " diamantes guardados." : "Llegaste al máximo."));
        refreshAll(s);
    }

    /** The city is there from the start: streets and every lot for sale around the centre. */
    static void prefill(ServerLevel l) {
        Plots d = get(l.getServer());
        if (d.streets < 2) { d.builtBlocks.clear(); d.streets = 2; d.setDirty(); }   // the streets changed: lay them again
        for (int bi = -R; bi <= R; bi++) for (int bj = -R; bj <= R; bj++) {
            if (centralBlock(bi, bj)) continue;
            int fbi = bi, fbj = bj;
            Lobby.PENDING.add(() -> d.ensureBuilt(l, key(fbi * PER, fbj * PER)));
        }
    }

    /** Streets around a city block: dark sidewalks, black asphalt with a grey dashed line, warm lamps. Built once per block. */
    void ensureBuilt(ServerLevel l, long lot) {
        if (l == null) return;
        int bi = Math.floorDiv(ki(lot), PER), bj = Math.floorDiv(kj(lot), PER);
        if (centralBlock(bi, bj)) return;   // the centre is CityPlan's
        long bk = key(bi, bj);
        if (!builtBlocks.add(bk)) return;
        setDirty();
        int bx = OX + bi * CELL, bz = OZ + bj * CELL;
        for (int a = -ROAD; a < CELL; a++) for (int c = -ROAD; c < CELL; c++) {
            int ra = a < 0 ? a + ROAD : a - PER * LOT, rc = c < 0 ? c + ROAD : c - PER * LOT;   // position across the street, or out of range
            boolean sa = ra >= 0 && ra < ROAD, sc = rc >= 0 && rc < ROAD;
            if (!sa && !sc) continue;
            int x = bx + a, z = bz + c;
            int across = sa && sc ? Math.min(ra, rc) : sa ? ra : rc, along = sa ? c : a;
            BlockState st;
            if (sa && sc) st = Blocks.BLACK_CONCRETE.defaultBlockState();
            else if (across == 0 || across == ROAD - 1) st = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            else if (across <= 1 || across >= ROAD - 2) st = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            else if (across == 3 && Math.floorMod(along, 6) < 3) st = Blocks.GRAY_CONCRETE.defaultBlockState();
            else st = Blocks.BLACK_CONCRETE.defaultBlockState();
            if (!(sa && sc) && across >= 2 && across <= 5 && across % 2 == 0 && (along <= 1 || along >= PER * LOT - 2)) st = Blocks.WHITE_CONCRETE.defaultBlockState();   // zebra crossing
            set(l, x, GROUND, z, st);
            if (sa && sc && (ra == 0 || ra == ROAD - 1) && (rc == 0 || rc == ROAD - 1)) {   // a neon post on each corner of the crossing
                for (int y = 1; y <= 3; y++) set(l, x, GROUND + y, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                set(l, x, GROUND + 4, z, ((bi + bj & 1) == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.OCHRE_FROGLIGHT).defaultBlockState());
            }
            if (sa && sc && ra == 1 && rc == 0) sign(l, new BlockPos(x, GROUND + 1, z), 8, net.minecraft.world.item.DyeColor.WHITE, "", "AV " + (bi + R + 1), "CALLE " + (bj + R + 1), "");
            if (!(sa && sc) && across == 1 && Math.floorMod(along, 16) == 8) {
                for (int y = 1; y <= 3; y++) set(l, x, GROUND + y, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                set(l, x, GROUND + 4, z, Blocks.LANTERN.defaultBlockState());
            }
        }
        for (int i = 0; i < PER; i++) for (int j = 0; j < PER; j++) { long k = key(bi * PER + i, bj * PER + j); if (!lots.containsKey(k)) floor(l, k, false); }
    }

    /** Sends HUD/menu state: lot under the player, their lots and guest lists, their house and the city's sizes. */
    static void sync(ServerPlayer p) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID me = p.getUUID(), clan = clanOf(s, me);
        String my = d.guestsOf(me).stream().map(u -> name(s, u)).collect(Collectors.joining(","));
        String to = d.guests.entrySet().stream().filter(e -> e.getValue().contains(me)).map(e -> name(s, e.getKey())).collect(Collectors.joining(","));
        String host = "";
        int here = NetworkMod.PlotInfo.HERE_NONE, guestsN = 0, lim = d.limit(me);
        if (p.level().dimension() == WORLD) {
            Long k = lotAt(p.blockPosition());
            if (k != null && !central(k)) {
                UUID h = d.lots.get(k);
                boolean home = d.homes.containsKey(me);
                if (h == null) here = !home || d.touches(me, k) ? NetworkMod.PlotInfo.HERE_BUYABLE : NetworkMod.PlotInfo.HERE_FREE;
                else {
                    here = home && !owns(s, me, h) && d.touches(me, k) && !d.clanOwners.containsKey(h) ? NetworkMod.PlotInfo.HERE_BUYABLE : NetworkMod.PlotInfo.HERE_OWNED;
                    host = d.ownerName(s, h); guestsN = d.guestsOf(h).size(); lim = d.limit(h);
                }
            }
        }
        PacketDistributor.sendToPlayer(p, new NetworkMod.PlotInfo(host, guestsN, lim, my, to, d.lotsOf(me) * 4 + here));
        // progress for the HUD and menus: house level, next cost, the pozo record, and how big the others are
        int lvl = d.level(me);
        int[] pr = Loot.get(s).of(me);
        Long homeK = d.homes.get(me);
        Map<String, Object> m = new LinkedHashMap<>();
        int nextCost = lvl >= MAX_LEVEL ? 0 : levelCost(lvl);
        Long on = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;   // on an extra lot of yours, MEJORAR grows that lot
        if (on != null && me.equals(d.lots.get(on)) && !on.equals(d.homes.get(me))) { int ll = d.lotLevel.getOrDefault(on, 1); nextCost = ll >= 4 ? 0 : levelCost(ll); }
        m.put("level", lvl); m.put("next", nextCost); m.put("maxLevel", MAX_LEVEL);
        m.put("notebook", Rooms.hasNotebook(p)); m.put("parcelPaid", Rooms.get(s).parcel.contains(me));
        m.put("exp", pr[0]); m.put("secured", pr[1]); m.put("lost", pr[2]); m.put("diamonds", pr[3]); m.put("deaths", pr[4]);
        m.put("lots", d.lotsOf(me)); m.put("maxLots", d.maxLots(me)); m.put("guests", d.limit(me));
        m.put("house", homeK == null ? -1 : 0);
        m.put("area", areaFor(lvl)); m.put("nextArea", lvl >= MAX_LEVEL ? 0 : areaFor(lvl + 1));
        if (homeK != null) { int[] q = d.square(me, homeK); m.put("hi", ki(homeK)); m.put("hj", kj(homeK)); m.put("mx", q[0]); m.put("mz", q[1]); }
        m.put("safe", Loot.safeDiamonds(p));
        if (clan != null && d.homes.containsKey(clan)) {
            int cl = d.level(clan);
            long ck = d.homes.get(clan);
            m.put("clanHome", Map.of("level", cl, "area", areaFor(cl), "next", cl >= MAX_LEVEL ? 0 : levelCost(cl), "i", ki(ck), "j", kj(ck)));
        }
        // sizes of every house in the city, biggest first, for "you vs the others"
        List<Integer> sizes = new ArrayList<>();
        d.homes.forEach((u, k) -> { if (!u.equals(CITY)) sizes.add(d.area(u, k) * 100 + d.lotsOf(u)); });
        sizes.sort((a, b) -> b - a);
        m.put("sizes", sizes.size() > 40 ? sizes.subList(0, 40) : sizes);
        Net.send(p, "me", m);
    }

    /** Everything the parcel map draws: every house (with its square), every extra lot, prices and what you can afford. */
    static void cityMap(ServerPlayer p) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID me = p.getUUID(), clan = clanOf(s, me);
        List<Map<String, Object>> hs = new ArrayList<>(), extra = new ArrayList<>();
        d.homes.forEach((u, k) -> {
            if (u.equals(CITY)) return;
            int[] q = d.square(u, k);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("i", ki(k)); m.put("j", kj(k)); m.put("name", d.ownerName(s, u)); m.put("lvl", d.level(u));
            m.put("mx", q[0]); m.put("mz", q[1]); m.put("area", q[2]); m.put("lots", d.lotsOf(u));
            m.put("me", u.equals(me)); m.put("clan", d.clanOwners.containsKey(u)); m.put("ours", u.equals(clan)); m.put("color", d.ownerColor(s, u));
            hs.add(m);
        });
        d.lots.forEach((k, u) -> {
            if (u.equals(CITY) || Long.valueOf(k).equals(d.homes.get(u))) return;
            extra.add(Map.of("i", ki(k), "j", kj(k), "name", d.ownerName(s, u), "me", u.equals(me) || u.equals(clan)));
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("homes", hs); out.put("extra", extra);
        out.put("price", HOME_PRICE); out.put("lotPrice", LOT_PRICE); out.put("r", R);
        out.put("have", p.getInventory().countItem(Items.DIAMOND)); out.put("safe", Loot.safeDiamonds(p));
        out.put("level", d.level(me)); out.put("next", d.level(me) >= MAX_LEVEL ? 0 : levelCost(d.level(me)));
        out.put("lots", d.lotsOf(me)); out.put("maxLots", d.maxLots(me)); out.put("exp", Loot.get(s).of(me)[0]);
        out.put("op", p.hasPermissions(2));
        List<Object> others = new ArrayList<>();   // everyone in the city, for the map
        ServerLevel city = s.getLevel(WORLD);
        if (city != null) for (ServerPlayer t : city.players()) if (t != p) others.add(List.of(t.getGameProfile().getName(), t.getBlockX(), t.getBlockZ()));
        if (FAKES) for (int i = 0; i < 8; i++) {   // the admin's pretend players, walking in circles around the centre
            double a = s.getTickCount() * 0.004 * (i % 2 == 0 ? 1 : -1) + i * 0.8, r = 30 + i * 22;
            others.add(List.of("Bot" + (i + 1), (int) (CityPlan.CX + Math.cos(a) * r), (int) (CityPlan.CZ + Math.sin(a) * r)));
        }
        out.put("players", others);
        Social.Clan c = Social.get(s).clanOf(me);
        if (c != null) {
            out.put("clanName", c.name); out.put("clanColor", c.color); out.put("clanHas", d.homes.containsKey(clan));
            if (d.homes.containsKey(clan)) { out.put("clanLevel", d.level(clan)); out.put("clanNext", d.level(clan) >= MAX_LEVEL ? 0 : levelCost(d.level(clan))); }
        }
        Net.send(p, "cityMap", out);
    }

    enum Access { NONE, GUEST, OWNER }

    static Access access(Player pl, LevelAccessor la, BlockPos pos) {
        if (!(la instanceof ServerLevel l) || pl instanceof ServerPlayer sp && staff(sp)) return Access.OWNER;
        if (l.dimension() == Lobby.WORLD || l.dimension() == OLD) return Access.GUEST;
        if (l.dimension() != WORLD) return Access.OWNER;
        if (pos.getY() < GROUND - 8) return Access.NONE;   // under the dirt is the city's bedrock layer
        Plots d = get(l.getServer());
        Optional<UUID> h = d.hostAt(pos);
        Long lot = lotAt(pos);
        if (h.isEmpty()) return lot == null || central(lot) ? Access.GUEST : Access.NONE;   // streets and the centre: seats yes, building no
        Long k = lotAt(pos);
        if (k != null && !d.inArea(h.get(), k, pos)) return Access.NONE;   // outside the house's square until it grows
        if (owns(l.getServer(), pl.getUUID(), h.get())) return Access.OWNER;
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
        boolean social = st.getBlock() instanceof StairBlock || st.getBlock() instanceof DoorBlock || st.getBlock() instanceof ButtonBlock || st.getBlock() instanceof ComputerBlock;
        if (a == Access.NONE || !social) e.setCanceled(true);
    }

    /** Private plots: strangers standing inside are moved to the road; HUD info refreshes every second. */
    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        // only someone else's lot is private; streets and free lots are open to everyone
        if (p.level().dimension() == WORLD && !staff(p) && p.getY() >= GROUND - 1) {
            Plots d = get(p.server);
            Long k = lotAt(p.blockPosition());
            UUID h = k == null ? null : d.lots.get(k);
            if (h != null && !owns(p.server, p.getUUID(), h) && !d.guestsOf(h).contains(p.getUUID())) {
                int x = OX + (Math.floorDiv(p.getBlockX() - OX, CELL) + 1) * CELL - ROAD / 2;   // nearest street to the east
                p.teleportTo(x + 0.5, GROUND + 1, p.getZ());
                no(p, "Esa parcela es privada.");
            }
        }
        sync(p);
        if (p.level().dimension() == WORLD) lotMap(p);
    }

    /**
     * Lots around the player for the ground outlines: i,j,kind,house,area,mx,mz,clan;
     * kind 0 yours (or your clan's), 1 for sale to you, 2 someone else's, 3 a neighbour you can take over.
     */
    static void lotMap(ServerPlayer p) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID me = p.getUUID(), clan = clanOf(s, me);
        Integer ci = lotIndex(p.getBlockX(), OX), cj = lotIndex(p.getBlockZ(), OZ);
        int bi = ci != null ? ci : Math.floorDiv(p.getBlockX() - OX, CELL) * PER, bj = cj != null ? cj : Math.floorDiv(p.getBlockZ() - OZ, CELL) * PER;
        boolean home = d.homes.containsKey(me);
        StringBuilder b = new StringBuilder();
        for (int i = bi - 6; i <= bi + 6; i++) for (int j = bj - 6; j <= bj + 6; j++) {
            long k = key(i, j);
            if (central(k)) continue;
            UUID o = d.lots.get(k);
            int kind = o == null ? (!home || d.touches(me, k) ? 1 : -1) : owns(s, me, o) ? 0 : home && d.touches(me, k) && !d.clanOwners.containsKey(o) ? 3 : 2;
            if (kind < 0) continue;
            int[] q = o == null ? new int[]{4, 4, areaFor(0)} : d.square(o, k);
            b.append(i).append(',').append(j).append(',').append(kind).append(',').append(0).append(',').append(q[2]).append(',').append(q[0]).append(',').append(q[1])
                .append(',').append(o != null && d.clanOwners.containsKey(o) ? 1 : 0).append(';');
        }
        Long hk = d.homes.get(me);
        if (hk == null && clan != null) hk = d.homes.get(clan);
        b.append("H");
        if (hk != null) { UUID ho = d.homes.containsKey(me) ? me : clan; int[] q = d.square(ho, hk); b.append(ki(hk)).append(',').append(kj(hk)).append(',').append(q[0] + q[2] / 2).append(',').append(q[1] + q[2] / 2); }
        PacketDistributor.sendToPlayer(p, new NetworkMod.LotMap(b.toString()));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy && (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD)) e.setCanceled(true);
    }

    // ------------------------------------------------------------------ the restart of the city (0.25)

    /** Diamonds in a stack, counting blocks of diamond and what's inside shulker boxes and bundles. */
    static int diamonds(ItemStack st, int depth) {
        if (st.isEmpty() || depth > 3) return 0;
        int n = st.is(Items.DIAMOND) ? st.getCount() : st.is(Items.DIAMOND_BLOCK) ? st.getCount() * 9 : 0;
        var cont = st.get(DataComponents.CONTAINER);
        if (cont != null) for (ItemStack in : cont.nonEmptyItems()) n += diamonds(in, depth + 1) * st.getCount();
        var bundle = st.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) for (ItemStack in : bundle.items()) n += diamonds(in, depth + 1) * st.getCount();
        return n;
    }

    /**
     * Once: the city started from zero, so every owner of the old parcel world gets back what they paid for it
     * (house, extra lots, levels) plus the diamonds they had left in chests there. Paid on their next login.
     */
    static void migrate(MinecraftServer s) {
        Plots d = get(s);
        if (d.migrated) return;
        d.migrated = true;
        d.setDirty();
        Plots o = old(s);
        ServerLevel ol = s.getLevel(OLD);
        Map<UUID, Integer> owed = new HashMap<>();
        o.homes.forEach((u, k) -> {
            if (u.equals(CITY)) return;
            var gp = s.getProfileCache() == null ? null : s.getProfileCache().get(u).orElse(null);
            if (gp != null && s.getPlayerList().isOp(gp)) return;   // staff never paid
            int spent = HOME_PRICE + Math.max(0, o.lotsOf(u) - 1) * LOT_PRICE;
            for (int i = 0; i < o.level(u); i++) spent += levelCost(i);
            owed.merge(u, spent, Integer::sum);
        });
        if (ol != null) o.lots.forEach((k, u) -> {
            if (u.equals(CITY)) return;
            int x0 = lotX(ki(k)), z0 = lotZ(kj(k)), n = 0;
            for (int cx = x0 >> 4; cx <= (x0 + LOT - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + LOT - 1) >> 4; cz++) {
                try {
                    var ch = ol.getChunk(cx, cz);
                    for (var be : ch.getBlockEntities().values()) {
                        BlockPos bp = be.getBlockPos();
                        if (bp.getX() < x0 || bp.getX() >= x0 + LOT || bp.getZ() < z0 || bp.getZ() >= z0 + LOT || !(be instanceof Container c)) continue;
                        for (int i = 0; i < c.getContainerSize(); i++) n += diamonds(c.getItem(i), 0);
                    }
                } catch (Exception ex) { NetworkMod.LOG.warn("refund scan failed at {},{}: {}", cx, cz, ex.toString()); }
            }
            if (n > 0) owed.merge(u, n, Integer::sum);
        });
        owed.forEach((u, n) -> d.refund.merge(u, n, Integer::sum));
        NetworkMod.LOG.info("NETWORK city restart: {} players get diamonds back ({} in total)", owed.size(), owed.values().stream().mapToInt(Integer::intValue).sum());
    }

    /** No monsters in the city or the rooms. */
    @SubscribeEvent
    public static void noMonsters(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy && (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Plots d = get(p.server);
        Integer n = d.refund.remove(p.getUUID());
        if (n == null || n <= 0) return;
        d.setDirty();
        for (int left = n; left > 0; left -= 64) {
            ItemStack st = new ItemStack(Items.DIAMOND, Math.min(64, left));
            Loot.mark(st, Loot.SAFE, Loot.RISK);
            if (!p.getInventory().add(st)) p.drop(st, false);
        }
        Fx.toast(p, Fx.CYAN, "LA CIUDAD EMPEZÓ DE CERO", "+" + n + " DIAMANTES GUARDADOS|Lo que pagaste por tu parcela y lo que tenías en cofres. Elegí tu lugar nuevo en el mapa [M].");
    }
}
