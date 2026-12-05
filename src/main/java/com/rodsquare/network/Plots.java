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

/**
 * Plot city: one flat world where every plot is a 16x16 lot in 4x4-lot city blocks with streets.
 * A home lot costs 5 diamonds; any free lot touching yours can be bought for 16. Neighbors by design.
 * Host + limited guest list, private by default.
 */
public final class Plots extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "parcelas"));
    static final int LOT = 16, PER = 4, ROAD = 8, CELL = PER * LOT + ROAD, OX = 0, OZ = -4000, GROUND = -60;
    static final int HOME_PRICE = 5, LOT_PRICE = 16;
    static final int BASE_GUESTS = 5, MAX_GUESTS = 20, UPGRADE_STEP = 5, UPGRADE_PRICE = 16;

    final Map<Long, UUID> lots = new HashMap<>();
    final Map<UUID, Long> homes = new HashMap<>();
    final Set<Long> builtBlocks = new HashSet<>();
    final Map<UUID, Set<UUID>> guests = new HashMap<>();
    final Map<UUID, Integer> limits = new HashMap<>();
    /** House level per owner (upgrades), and the numbered pre-built houses: lot -> house number. */
    final Map<UUID, Integer> level = new HashMap<>();
    final Map<Long, Integer> houses = new HashMap<>();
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
        return home != null && home == k ? Math.min(LOT, 8 + 2 * level(owner)) : LOT;
    }

    static int areaFor(int level) { return Math.min(LOT, 8 + 2 * level); }

    boolean inArea(UUID owner, long k, BlockPos pos) {
        int a = area(owner, k), m = (LOT - a) / 2;
        int lx = pos.getX() - lotX(ki(k)), lz = pos.getZ() - lotZ(kj(k));
        return lx >= m && lx < m + a && lz >= m && lz < m + a;
    }

    static long key(int i, int j) { return ((long) i << 32) | (j & 0xFFFFFFFFL); }
    static int ki(long k) { return (int) (k >> 32); }
    static int kj(long k) { return (int) k; }

    static Plots get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Plots::new, Plots::load, null), "network_plots");
    }

    static Plots load(CompoundTag t, HolderLookup.Provider p) {
        Plots d = new Plots();
        CompoundTag lt = t.getCompound("lots"), h = t.getCompound("homes"), g = t.getCompound("guests"), l = t.getCompound("limits");
        for (String k : lt.getAllKeys()) d.lots.put(Long.parseLong(k), lt.getUUID(k));
        for (String k : h.getAllKeys()) d.homes.put(UUID.fromString(k), h.getLong(k));
        for (long b : t.getLongArray("built")) d.builtBlocks.add(b);
        for (String k : l.getAllKeys()) d.limits.put(UUID.fromString(k), l.getInt(k));
        CompoundTag lv = t.getCompound("level"), hs = t.getCompound("houses");
        for (String k : lv.getAllKeys()) d.level.put(UUID.fromString(k), lv.getInt(k));
        for (String k : hs.getAllKeys()) d.houses.put(Long.parseLong(k), hs.getInt(k));
        for (String k : g.getAllKeys()) {
            Set<UUID> s = new HashSet<>();
            for (Tag e : g.getList(k, Tag.TAG_STRING)) s.add(UUID.fromString(e.getAsString()));
            d.guests.put(UUID.fromString(k), s);
        }
        // pre-city plots (old grid): owners already paid, give them a home lot in the city
        CompoundTag old = t.getCompound("owners");
        for (String k : old.getAllKeys()) { UUID u = UUID.fromString(k); if (!d.homes.containsKey(u)) d.claimHome(u); }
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
        CompoundTag lv = new CompoundTag(), hs = new CompoundTag();
        level.forEach((k, v) -> lv.putInt(k.toString(), v));
        houses.forEach((k, v) -> hs.putInt(Long.toString(k), v));
        t.put("level", lv); t.put("houses", hs);
        t.putLongArray("built", builtBlocks.stream().mapToLong(Long::longValue).toArray());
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

    /** Homes go on alternate lots of each block, spiralling out from the center, so every home has free lots around it to grow into. */
    long claimHome(UUID u) {
        for (int r = 0; ; r++) for (int bi = -r; bi <= r; bi++) for (int bj = -r; bj <= r; bj++) {
            if (Math.max(Math.abs(bi), Math.abs(bj)) != r) continue;
            for (int[] c : new int[][]{{1, 1}, {3, 1}, {1, 3}, {3, 3}}) {
                long k = key(bi * PER + c[0] - 1, bj * PER + c[1] - 1);
                if (!lots.containsKey(k)) { lots.put(k, u); homes.put(u, k); setDirty(); return k; }
            }
        }
    }

    static String name(MinecraftServer s, UUID u) {
        return s.getProfileCache() == null ? "?" : s.getProfileCache().get(u).map(gp -> gp.getName()).orElse("?");
    }

    static void tp(ServerPlayer p, long k) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return;
        get(p.server).ensureBuilt(l, k);
        Fx.travel(p);
        p.teleportTo(l, lotX(ki(k)) + LOT / 2 + 0.5, GROUND + 1, lotZ(kj(k)) + LOT / 2 + 0.5, p.getYRot(), p.getXRot());
    }

    static void msg(ServerPlayer p, String s) { Fx.toast(p, Fx.YELLOW, "PARCELAS", s); }
    static void no(ServerPlayer p, String s) { Fx.err(p, "PARCELAS", s); }

    /** Takes n diamonds from the inventory, all or nothing. */
    static boolean pay(ServerPlayer p, int n) {
        if (p.hasPermissions(2)) return true;   // staff can test and build without paying
        if (p.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) < n) return false;
        p.getInventory().clearOrCountMatchingItems(st -> st.is(net.minecraft.world.item.Items.DIAMOND), n, p.inventoryMenu.getCraftSlots());
        return true;
    }

    static void handle(ServerPlayer p, int action, String arg) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        switch (action) {
            case NetworkMod.GO_SPAWN -> Lobby.send(p);
            case NetworkMod.GO_WORLD -> Computers.offerSpawns(p);
            case NetworkMod.GO_PLOT -> {
                Long k = d.homes.get(p.getUUID());
                if (k == null) {   // no home yet: drop them on the main street to pick a lot
                    ServerLevel l = s.getLevel(WORLD);
                    if (l == null) return;
                    Fx.travel(p);
                    p.teleportTo(l, OX - ROAD / 2.0, GROUND + 1, OZ + LOT * 2 + 0.5, 270, 0);
                    msg(p, "Los lotes con bandera amarilla están en venta. Parate en uno y compralo: N → PARCELAS (" + HOME_PRICE + " diamantes).");
                    return;
                }
                tp(p, k);
            }
            case NetworkMod.BUY_LOT -> {
                Long k = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;
                if (k == null) { no(p, "Parate adentro de un lote."); return; }
                boolean home = d.homes.containsKey(p.getUUID());
                UUID owner = d.lots.get(k);
                if (!home) {   // first lot: any free one (or a pre-built house), it becomes your house
                    if (owner != null) { no(p, "Ese lote ya tiene dueño. Buscá uno con bandera amarilla."); return; }
                    if (!pay(p, HOME_PRICE)) { no(p, "Tu primer lote cuesta " + HOME_PRICE + " diamantes en el inventario."); return; }
                    d.lots.put(k, p.getUUID()); d.homes.put(p.getUUID(), k); d.setDirty();
                    if (d.houses.containsKey(k)) set(s.getLevel(WORLD), lotX(ki(k)) + 1, GROUND + 1, lotZ(kj(k)) + 1, Blocks.AIR.defaultBlockState());
                    else floor(s.getLevel(WORLD), k, true);
                    Fx.burst(p, net.minecraft.core.particles.ParticleTypes.WAX_ON, 30);
                    msg(p, d.houses.containsKey(k) ? "¡La CASA " + d.houses.get(k) + " es tuya! Lo que asegures acá queda a salvo." : "¡Es tuyo! Construí tu casa adentro del borde amarillo.");
                    Net.send(p, "claimed", java.util.Map.of("house", d.houses.getOrDefault(k, 0)));
                    break;
                }
                if (p.getUUID().equals(owner)) { no(p, "Ese lote ya es tuyo."); return; }
                if (!d.touches(p.getUUID(), k)) { no(p, "Para crecer, el lote tiene que estar pegado a los tuyos."); return; }
                if (CITY.equals(owner)) { no(p, "Ese lote es de la ciudad: no se vende."); return; }
                if (!p.hasPermissions(2) && d.lotsOf(p.getUUID()) >= d.maxLots(p.getUUID())) { no(p, "Tu casa nivel " + d.level(p.getUUID()) + " permite " + d.maxLots(p.getUUID()) + " lotes. Mejorala para crecer."); return; }
                if (!pay(p, LOT_PRICE)) { no(p, "Agrandar cuesta " + LOT_PRICE + " diamantes en el inventario."); return; }
                if (owner != null) {   // a neighbour: their whole build moves to a free lot nearby
                    long to = d.relocate(s.getLevel(WORLD), k, owner);
                    ServerPlayer o = s.getPlayerList().getPlayer(owner);
                    if (o != null) Fx.toast(o, Fx.YELLOW, "PARCELAS", p.getGameProfile().getName() + " agrandó su casa: la tuya se mudó entera a un lote vecino. Seguí el marcador TU CASA.");
                    msg(p, "Le hiciste lugar: la casa de " + name(s, owner) + " se mudó a otro lote.");
                }
                d.lots.put(k, p.getUUID()); d.setDirty();
                floor(s.getLevel(WORLD), k, true);
                Fx.burst(p, net.minecraft.core.particles.ParticleTypes.WAX_ON, 30);
                msg(p, "Tu terreno creció: ya tenés " + d.lotsOf(p.getUUID()) + " lotes.");
            }
            case NetworkMod.INVITE -> {
                ServerPlayer t = s.getPlayerList().getPlayerByName(arg);
                if (!d.homes.containsKey(p.getUUID())) { no(p, "Primero comprá tu parcela."); return; }
                if (t == null || t == p) { no(p, "Ese jugador no está conectado."); return; }
                Set<UUID> g = d.guestsOf(p.getUUID());
                if (g.size() >= d.limit(p.getUUID())) { no(p, "Llegaste al límite de invitados (" + d.limit(p.getUUID()) + ")."); return; }
                g.add(t.getUUID()); d.setDirty();
                msg(p, t.getGameProfile().getName() + " ahora puede entrar a tu parcela.");
                msg(t, p.getGameProfile().getName() + " te invitó a su parcela. Entrá desde N → PARCELAS.");
            }
            case NetworkMod.UNINVITE -> {
                d.guestsOf(p.getUUID()).removeIf(u -> name(s, u).equalsIgnoreCase(arg)); d.setDirty();
                msg(p, arg + " ya no está invitado.");
            }
            case NetworkMod.VISIT -> d.homes.entrySet().stream()
                .filter(e -> name(s, e.getKey()).equalsIgnoreCase(arg) && d.guestsOf(e.getKey()).contains(p.getUUID()))
                .findFirst().ifPresentOrElse(e -> tp(p, e.getValue()), () -> no(p, "No tenés invitación a esa parcela."));
            case NetworkMod.UPGRADE -> levelUp(p);
            default -> { }
        }
        sync(p);
    }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    /** Owned lots are lawn, free lots are bare dirt "for sale". */
    static void floor(ServerLevel l, long k, boolean owned) {
        if (l == null) return;
        int x = lotX(ki(k)), z = lotZ(kj(k));
        for (int a = 0; a < LOT; a++) for (int c = 0; c < LOT; c++) set(l, x + a, GROUND, z + c, Blocks.GRASS_BLOCK.defaultBlockState());
        // a yellow flag on the corner of every lot for sale
        set(l, x + 1, GROUND + 1, z + 1, owned ? Blocks.AIR.defaultBlockState() : Blocks.YELLOW_BANNER.defaultBlockState());
    }

    /** Nearest free lot to `from`, preferring one that touches the owner's other lots. */
    long freeNear(long from, UUID owner) {
        int i0 = ki(from), j0 = kj(from);
        Long any = null;
        for (int r = 1; r < 40; r++) for (int i = i0 - r; i <= i0 + r; i++) for (int j = j0 - r; j <= j0 + r; j++) {
            if (Math.max(Math.abs(i - i0), Math.abs(j - j0)) != r) continue;
            long k = key(i, j);
            if (lots.containsKey(k)) continue;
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
        for (int y = GROUND - 3; y <= GROUND + 100; y++) for (int dx = 0; dx < LOT; dx++) for (int dz = 0; dz < LOT; dz++) {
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
        for (var e : l.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(fx, GROUND - 3, fz, fx + LOT, GROUND + 101, fz + LOT), en -> true))
            e.teleportTo(e.getX() + tx - fx, e.getY(), e.getZ() + tz - fz);
        for (int y = GROUND + 100; y >= GROUND; y--) for (int dx = 0; dx < LOT; dx++) for (int dz = 0; dz < LOT; dz++) {
            a.set(fx + dx, y, fz + dz);
            var be = l.getBlockEntity(a);
            if (be != null) net.minecraft.world.Clearable.tryClear(be);   // empty containers first so nothing drops
            l.setBlock(a, y == GROUND ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        lots.put(to, owner);
        if (Long.valueOf(from).equals(homes.get(owner))) homes.put(owner, to);
        setDirty();
        return to;
    }

    /** Next house level: secured diamonds only, cost doubles every level, and one secured expedition per level. */
    static void levelUp(ServerPlayer p) {
        Plots d = get(p.server);
        UUID u = p.getUUID();
        if (!d.homes.containsKey(u)) { no(p, "Primero reclamá una casa."); return; }
        int lvl = d.level(u);
        if (lvl >= MAX_LEVEL) { no(p, "Tu casa ya está al máximo."); return; }
        Long k = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;
        if (k == null || !u.equals(d.lots.get(k))) { no(p, "Para mejorar tenés que estar en tu casa."); return; }
        int exp = Loot.get(p.server).of(u)[0];
        if (!p.hasPermissions(2) && exp < lvl + 1) { no(p, "Nivel " + (lvl + 1) + " pide " + (lvl + 1) + " expediciones aseguradas. Llevás " + exp + "."); return; }
        int cost = levelCost(lvl);
        if (!Loot.paySafe(p, cost)) { no(p, "Nivel " + (lvl + 1) + " cuesta " + cost + " diamantes ASEGURADOS."); return; }
        d.level.put(u, lvl + 1);
        d.setDirty();
        long home = d.homes.get(u);
        int from = areaFor(lvl), to = areaFor(lvl + 1);
        // the border of the house's square grows outward: sparks along the new edge for everyone around
        ServerLevel l = (ServerLevel) p.level();
        int x0 = lotX(ki(home)), z0 = lotZ(kj(home)), m = (LOT - to) / 2;
        for (int t = 0; t < to; t++) for (int[] c : new int[][]{{m + t, m}, {m + t, m + to - 1}, {m, m + t}, {m + to - 1, m + t}})
            l.sendParticles(net.minecraft.core.particles.ParticleTypes.WAX_ON, x0 + c[0] + 0.5, GROUND + 1.2, z0 + c[1] + 0.5, 3, 0.2, 0.3, 0.2, 0.02);
        Fx.burst(p, net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING, 60);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 0.8f);
        Net.send(p, "grow", java.util.Map.of("i", ki(home), "j", kj(home), "from", from, "to", to, "level", lvl + 1));
        String what = to > from ? "Tu casa ahora mide " + to + "×" + to + "." : "Ya podés sumar " + (d.maxLots(u) - 1) + (d.maxLots(u) == 2 ? " lote vecino." : " lotes vecinos.");
        Fx.toast(p, Fx.YELLOW, "CASA MEJORADA · NIVEL " + (lvl + 1), what + "|" + (lvl + 1 < MAX_LEVEL ? "Próximo nivel: " + levelCost(lvl + 1) + " diamantes asegurados." : "Llegaste al máximo."));
        sync(p);
        lotMap(p);
    }

    /** The plot city is there from the start: streets and every lot for sale, around the center. */
    static void prefill(ServerLevel l) {
        Plots d = get(l.getServer());
        for (int bi = -3; bi <= 3; bi++) for (int bj = -3; bj <= 3; bj++) {
            int fbi = bi, fbj = bj;
            Lobby.PENDING.add(() -> {
                d.ensureBuilt(l, key(fbi * PER, fbj * PER));
                for (int i = 0; i < PER; i++) for (int j = 0; j < PER; j++) { long k = key(fbi * PER + i, fbj * PER + j); floor(l, k, d.lots.containsKey(k)); }
            });
        }
    }

    /** Streets around a city block: sidewalks, asphalt with a dashed line, street lamps. Built once per block. */
    void ensureBuilt(ServerLevel l, long lot) {
        if (l == null) return;
        int bi = Math.floorDiv(ki(lot), PER), bj = Math.floorDiv(kj(lot), PER);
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
            if (sa && sc) st = Blocks.GRAY_CONCRETE.defaultBlockState();
            else if (across <= 1 || across >= ROAD - 2) st = Blocks.POLISHED_ANDESITE.defaultBlockState();
            else if ((across == 3 || across == 4) && Math.floorMod(along, 6) < 3 && across == 3) st = Blocks.WHITE_CONCRETE.defaultBlockState();
            else st = Blocks.GRAY_CONCRETE.defaultBlockState();
            set(l, x, GROUND, z, st);
            if (!(sa && sc) && across == 1 && Math.floorMod(along, 16) == 8) {
                for (int y = 1; y <= 3; y++) set(l, x, GROUND + y, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                set(l, x, GROUND + 4, z, Blocks.LANTERN.defaultBlockState());
            }
        }
        for (int i = 0; i < PER; i++) for (int j = 0; j < PER; j++) { long k = key(bi * PER + i, bj * PER + j); floor(l, k, lots.containsKey(k)); }
    }

    /** Sends HUD/menu state: lot under the player, their lots and guest lists. */
    static void sync(ServerPlayer p) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        String my = d.guestsOf(p.getUUID()).stream().map(u -> name(s, u)).collect(Collectors.joining(","));
        String to = d.guests.entrySet().stream().filter(e -> e.getValue().contains(p.getUUID())).map(e -> name(s, e.getKey())).collect(Collectors.joining(","));
        String host = "";
        int here = NetworkMod.PlotInfo.HERE_NONE, guestsN = 0, lim = d.limit(p.getUUID());
        if (p.level().dimension() == WORLD) {
            Long k = lotAt(p.blockPosition());
            if (k != null) {
                UUID h = d.lots.get(k);
                boolean home = d.homes.containsKey(p.getUUID());
                if (h == null) here = !home || d.touches(p.getUUID(), k) ? NetworkMod.PlotInfo.HERE_BUYABLE : NetworkMod.PlotInfo.HERE_FREE;
                else {
                    here = home && !h.equals(p.getUUID()) && d.touches(p.getUUID(), k) ? NetworkMod.PlotInfo.HERE_BUYABLE : NetworkMod.PlotInfo.HERE_OWNED;
                    host = name(s, h); guestsN = d.guestsOf(h).size(); lim = d.limit(h);
                }
            }
        }
        PacketDistributor.sendToPlayer(p, new NetworkMod.PlotInfo(host, guestsN, lim, my, to, d.lotsOf(p.getUUID()) * 4 + here));
        // progress for the HUD and menus: house level, next cost, the pozo record
        int lvl = d.level(p.getUUID());
        int[] pr = Loot.get(s).of(p.getUUID());
        Long homeK = d.homes.get(p.getUUID());
        java.util.Map<String, Object> me = new java.util.LinkedHashMap<>();
        me.put("level", lvl); me.put("next", lvl >= MAX_LEVEL ? 0 : levelCost(lvl)); me.put("maxLevel", MAX_LEVEL);
        me.put("exp", pr[0]); me.put("secured", pr[1]); me.put("lost", pr[2]);
        me.put("lots", d.lotsOf(p.getUUID())); me.put("maxLots", d.maxLots(p.getUUID())); me.put("guests", d.limit(p.getUUID()));
        me.put("house", homeK == null ? -1 : d.houses.getOrDefault(homeK, 0));
        me.put("area", areaFor(lvl)); me.put("nextArea", lvl >= MAX_LEVEL ? 0 : areaFor(lvl + 1));
        me.put("safe", Loot.safeDiamonds(p));
        Net.send(p, "me", me);
    }

    enum Access { NONE, GUEST, OWNER }

    static Access access(Player pl, LevelAccessor la, BlockPos pos) {
        if (!(la instanceof ServerLevel l) || pl.hasPermissions(2)) return Access.OWNER;
        if (l.dimension() == Lobby.WORLD) return Access.GUEST;
        if (l.dimension() != WORLD) return Access.OWNER;
        Plots d = get(l.getServer());
        Optional<UUID> h = d.hostAt(pos);
        if (h.isEmpty()) return Access.NONE;
        Long k = lotAt(pos);
        if (k != null && !d.inArea(h.get(), k, pos)) return Access.NONE;   // outside the house's square until it grows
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
        boolean social = st.getBlock() instanceof StairBlock || st.getBlock() instanceof DoorBlock || st.getBlock() instanceof ButtonBlock;
        if (a == Access.NONE || !social) e.setCanceled(true);
    }

    /** Private plots: strangers standing inside are moved to the road; HUD info refreshes every second. */
    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        // only someone else's lot is private; streets and free lots are open to everyone
        if (p.level().dimension() == WORLD && get(p.server).hostAt(p.blockPosition()).isPresent() && access(p, p.level(), p.blockPosition()) == Access.NONE) {
            int x = OX + (Math.floorDiv(p.getBlockX() - OX, CELL) + 1) * CELL - ROAD / 2;   // nearest street to the east
            p.teleportTo(x + 0.5, GROUND + 1, p.getZ());
            no(p, "Esa parcela es privada.");
        }
        sync(p);
        if (p.level().dimension() == WORLD) lotMap(p);
    }

    /** Lots around the player for the ground outlines: i,j,kind (0 mine, 1 buyable, 2 someone else's). */
    static void lotMap(ServerPlayer p) {
        Plots d = get(p.server);
        Integer ci = lotIndex(p.getBlockX(), OX), cj = lotIndex(p.getBlockZ(), OZ);
        int bi = ci != null ? ci : Math.floorDiv(p.getBlockX() - OX, CELL) * PER, bj = cj != null ? cj : Math.floorDiv(p.getBlockZ() - OZ, CELL) * PER;
        StringBuilder b = new StringBuilder();
        for (int i = bi - 6; i <= bi + 6; i++) for (int j = bj - 6; j <= bj + 6; j++) {
            long k = key(i, j);
            UUID o = d.lots.get(k);
            boolean home = d.homes.containsKey(p.getUUID());
            int kind = o == null ? (!home || d.touches(p.getUUID(), k) ? 1 : -1) : o.equals(p.getUUID()) ? 0 : home && d.touches(p.getUUID(), k) ? 3 : 2;
            int area = o == null ? areaFor(0) : d.area(o, k);
            if (kind >= 0) b.append(i).append(',').append(j).append(',').append(kind).append(',').append(d.houses.getOrDefault(k, 0)).append(',').append(area).append(';');
        }
        Long home = d.homes.get(p.getUUID());
        b.append("H").append(home == null ? "" : ki(home) + "," + kj(home));
        PacketDistributor.sendToPlayer(p, new NetworkMod.LotMap(b.toString()));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy && (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD)) e.setCanceled(true);
    }
}
