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
 * Every lot costs 10 diamonds and starts as an 8×8 square where you choose; each lot grows on its own to 12×12 and
 * then to the whole 16×16 (8 and 16 saved diamonds). There is no limit on lots; a lot can be sold for a quarter.
 * A clan can own one parcel together: every member builds there and any member can pay to upgrade it.
 * Host + limited guest list, private by default.
 */
public final class Plots extends SavedData {
    static final ResourceKey<Level> WORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "ciudad"));
    /** The first parcel world (0.15–0.24): kept on disk, read once to give diamonds back when the city restarted. */
    static final ResourceKey<Level> OLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("network", "parcelas"));
    static final int LOT = 16, PER = 4, ROAD = 8, CELL = PER * LOT + ROAD, OX = 0, OZ = CityPlan.OZ, GROUND = CityPlan.G;
    static final int HOME_PRICE = 10, LOT_PRICE = 10;
    static final int BASE_GUESTS = 5, MAX_GUESTS = 20, UPGRADE_STEP = 5, UPGRADE_PRICE = 16;
    /** City blocks drawn on the parcel map and built at start: -R..R around the centre. */
    static final int R = 5;   // 0.60.9: 11×11 blocks (was 7×7)

    final Map<Long, UUID> lots = new HashMap<>();
    final Map<UUID, Long> homes = new HashMap<>();
    final Set<Long> builtBlocks = new HashSet<>();
    int streets;
    final Map<UUID, Set<UUID>> guests = new HashMap<>();
    /** Who comes into a house: 0 nobody (only its owners), 1 friends and the ones invited by name, 2 everyone. */
    final Map<UUID, Integer> open = new HashMap<>();
    int open(UUID h) { return open.getOrDefault(h, 1); }
    /** Not an owner, but let in. */
    boolean lets(MinecraftServer s, UUID h, UUID u) {
        int o = open(h);
        return o == 2 || o == 1 && (guestsOf(h).contains(u) || Social.get(s).fr(h).contains(u));
    }
    final Map<UUID, Integer> limits = new HashMap<>();
    /** (Until 0.32 a house had one level, 0-8: kept only to turn old saves into lot sizes.) The numbered pre-built houses of the old town: lot -> house number. */
    final Map<UUID, Integer> level = new HashMap<>();
    final Map<Long, Integer> houses = new HashMap<>();
    /** Where the owner put the build square inside the home lot: centre x * 16 + z, in lot blocks. */
    final Map<UUID, Integer> spot = new HashMap<>();
    /** Clan parcels: the owner id of the parcel -> the clan's id in Social. */
    final Map<UUID, String> clanOwners = new HashMap<>();
    /** Diamonds owed to players from the old parcel world, paid on their next login. */
    final Map<UUID, Integer> refund = new HashMap<>();
    boolean migrated;
    /** 0.70: lots still to be moved out of the avenues {from, to} (kept across a restart), and owners to tell about it. */
    final List<long[]> moving = new ArrayList<>();
    final Set<UUID> moved = new HashSet<>();
    static final UUID CITY = UUID.nameUUIDFromBytes("network-city".getBytes());

    /** Every lot grows on its own, in three sizes: 8×8, 12×12 and the whole 16×16. */
    static final int LOT_MAX = 3;
    static int areaOf(int lvl) { return lvl <= 1 ? 8 : lvl == 2 ? 12 : LOT; }
    /** What the next size costs for a lot of this size, in saved diamonds: 8, then 16; nothing once it is whole. */
    static int upCost(int lvl) { return lvl <= 1 ? 8 : lvl == 2 ? 16 : 0; }
    /** What a lot of this size has cost in all (10 + 8 + 16), and what selling it gives back: a quarter, rounded down. */
    static int paidFor(int lvl) { return LOT_PRICE + (lvl >= 2 ? 8 : 0) + (lvl >= 3 ? 16 : 0); }
    static int sellValue(int lvl) { return paidFor(lvl) / 4; }

    /** The size of each owned lot (1-3) and, for the ones not yet whole, the corner of their square inside the lot (x * 16 + z). */
    final Map<Long, Integer> lotLevel = new HashMap<>(), lotBox = new HashMap<>();
    /** Lots that were sold with something built on them: their ground is left as it is. */
    final Set<Long> kept = new HashSet<>();
    /** Which rules the saved numbers follow: 2 = a size per lot. */
    int rules = 2;

    int lvl(long k) { return Math.max(1, Math.min(LOT_MAX, lotLevel.getOrDefault(k, LOT_MAX))); }
    int area(UUID owner, long k) { return areaOf(lvl(k)); }

    /** The build square on lot k: {x offset, z offset, side} inside the lot. */
    int[] square(UUID owner, long k) {
        int a = areaOf(lvl(k));
        if (a >= LOT) return new int[]{0, 0, LOT};
        int b = lotBox.getOrDefault(k, (LOT - a) / 2 * 17);
        return new int[]{Math.min(LOT - a, b / 16), Math.min(LOT - a, b % 16), a};
    }

    /** A lot just bought: an 8×8 square around the chosen spot, one block clear of the lot's edge, so two unfinished lots never touch. */
    void start(long k, int sx, int sz) {
        lotLevel.put(k, 1);
        lotBox.put(k, Math.max(1, Math.min(LOT - 9, sx - 4)) * 16 + Math.max(1, Math.min(LOT - 9, sz - 4)));
    }

    /** The lot's next size: the bigger square holds the one it grows from, and keeps clear of the edge whenever it can. */
    void grow(long k) {
        int[] q = square(null, k), n = new int[2];
        int lv = lvl(k) + 1, a = areaOf(lv);
        lotLevel.put(k, lv);
        if (a >= LOT) { lotBox.remove(k); return; }
        for (int d = 0; d < 2; d++) {
            int c = Math.max(1, Math.min(LOT - a - 1, q[d] + q[2] / 2 - a / 2));
            n[d] = Math.max(Math.min(c, q[d]), q[d] + q[2] - a);
        }
        lotBox.put(k, n[0] * 16 + n[1]);
    }

    /** All the ground someone can build on, in blocks: what "the biggest house" is measured by. */
    int size(UUID u) { int n = 0; for (var en : lots.entrySet()) if (en.getValue().equals(u)) { int a = areaOf(lvl(en.getKey())); n += a * a; } return n; }
    /** How far someone has grown, for the guest limit: one for every size above the first and every lot after the first. */
    int power(UUID u) { int n = -1; for (var en : lots.entrySet()) if (en.getValue().equals(u)) n += lvl(en.getKey()); return Math.max(0, n); }

    /**
     * 0.33: the one house level (0-8) became a size per lot. Every square stays where it was and nobody's shrinks:
     * 8 stays 8×8, 10 and 12 become 12×12, 14 and 16 the whole lot. The guest limit earned with the old levels is kept.
     */
    void upgradeRules() {
        Map<Long, Integer> lv = new HashMap<>();
        lotBox.clear();
        for (var en : lots.entrySet()) {
            long k = en.getKey();
            UUID u = en.getValue();
            boolean home = Long.valueOf(k).equals(homes.get(u));
            int old = Math.min(LOT, 8 + 2 * (home ? level.getOrDefault(u, 0) : lotLevel.getOrDefault(k, 4)));
            int s = home ? spot.getOrDefault(u, 8 * 16 + 8) : 8 * 16 + 8;
            int[] was = {Math.max(0, Math.min(LOT - old, s / 16 - old / 2)), Math.max(0, Math.min(LOT - old, s % 16 - old / 2))}, at = new int[2];
            int n = old <= 8 ? 1 : old <= 12 ? 2 : 3, a = areaOf(n);
            lv.put(k, n);
            if (a >= LOT) continue;
            for (int d = 0; d < 2; d++) {
                int c = Math.max(1, Math.min(LOT - a - 1, was[d] + old / 2 - a / 2));
                at[d] = Math.max(Math.min(c, was[d]), was[d] + old - a);
            }
            lotBox.put(k, at[0] * 16 + at[1]);
        }
        for (UUID u : homes.keySet()) limits.merge(u, BASE_GUESTS + 2 * level.getOrDefault(u, 0), Math::max);
        lotLevel.clear();
        lotLevel.putAll(lv);
        rules = 2;
        setDirty();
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
    /** The city's own land (0.70): the centre and the four avenues' blocks. Not for sale, built by CityPlan. */
    static boolean cityBlock(int bi, int bj) { return CityPlan.cityBlock(bi, bj); }
    static boolean city(long k) { return cityBlock(Math.floorDiv(ki(k), PER), Math.floorDiv(kj(k), PER)); }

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
        long[] mv = t.getLongArray("moving");
        for (int i = 0; i + 1 < mv.length; i += 2) d.moving.add(new long[]{mv[i], mv[i + 1]});
        for (Tag e : t.getList("moved", Tag.TAG_STRING)) d.moved.add(UUID.fromString(e.getAsString()));
        CompoundTag lb = t.getCompound("lotBox");
        for (String k2 : lb.getAllKeys()) d.lotBox.put(Long.parseLong(k2), lb.getInt(k2));
        for (long k2 : t.getLongArray("kept")) d.kept.add(k2);
        d.rules = t.getInt("rules");
        for (String k : g.getAllKeys()) {
            Set<UUID> s = new HashSet<>();
            for (Tag e : g.getList(k, Tag.TAG_STRING)) s.add(UUID.fromString(e.getAsString()));
            d.guests.put(UUID.fromString(k), s);
        }
        CompoundTag op = t.getCompound("open");
        for (String k : op.getAllKeys()) d.open.put(UUID.fromString(k), op.getInt(k));
        if (d.rules < 2) d.upgradeRules();
        if (d.rules < 4) { for (long bk : d.builtBlocks) RESTREET.add(bk); d.rules = 4; d.setDirty(); }
        if (d.rules < 3) { for (Long k2 : d.lots.keySet()) d.lotLevel.put(k2, LOT_MAX); d.lotBox.clear(); d.rules = 3; d.setDirty(); }   // 0.60.3 made every lot then owned whole (kept: their old sizes were not kept); new ones start 8×8 again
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
        CompoundTag op = new CompoundTag();
        open.forEach((k, v) -> op.putInt(k.toString(), v));
        t.put("open", op);
        CompoundTag lv = new CompoundTag(), hs = new CompoundTag(), sp = new CompoundTag(), co = new CompoundTag(), rf = new CompoundTag();
        level.forEach((k, v) -> lv.putInt(k.toString(), v));
        houses.forEach((k, v) -> hs.putInt(Long.toString(k), v));
        spot.forEach((k, v) -> sp.putInt(k.toString(), v));
        clanOwners.forEach((k, v) -> co.putString(k.toString(), v));
        refund.forEach((k, v) -> rf.putInt(k.toString(), v));
        t.put("level", lv); t.put("houses", hs); t.put("spot", sp); t.put("clanOwners", co); t.put("refund", rf);
        t.putBoolean("migrated", migrated);
        long[] mv = new long[moving.size() * 2];
        for (int i = 0; i < moving.size(); i++) { mv[i * 2] = moving.get(i)[0]; mv[i * 2 + 1] = moving.get(i)[1]; }
        t.putLongArray("moving", mv);
        ListTag mo = new ListTag();
        moved.forEach(u -> mo.add(StringTag.valueOf(u.toString())));
        t.put("moved", mo);
        t.putLongArray("built", builtBlocks.stream().mapToLong(Long::longValue).toArray());
        t.putInt("streets", streets);
        CompoundTag ll = new CompoundTag();
        lotLevel.forEach((k2, v) -> ll.putInt(Long.toString(k2), v));
        t.put("lotLevel", ll);
        CompoundTag lb = new CompoundTag();
        lotBox.forEach((k2, v) -> lb.putInt(Long.toString(k2), v));
        t.put("lotBox", lb);
        t.putLongArray("kept", kept.stream().mapToLong(Long::longValue).toArray());
        t.putInt("rules", rules);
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

    int limit(UUID host) { return Math.max(limits.getOrDefault(host, BASE_GUESTS), BASE_GUESTS + 2 * power(host)); }
    Set<UUID> guestsOf(UUID host) { return guests.computeIfAbsent(host, k -> new HashSet<>()); }
    int lotsOf(UUID u) { return (int) lots.values().stream().filter(u::equals).count(); }

    Optional<UUID> hostAt(BlockPos pos) { Long k = lotAt(pos); return k == null ? Optional.empty() : Optional.ofNullable(lots.get(k)); }

    boolean touches(UUID u, long k) {
        int i = ki(k), j = kj(k);
        for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {   // the lot beside, in front or behind, in the same block (not across the street)
            int ni = i + dd[0], nj = j + dd[1];
            if (Math.floorDiv(ni, PER) != Math.floorDiv(i, PER) || Math.floorDiv(nj, PER) != Math.floorDiv(j, PER)) continue;
            if (u.equals(lots.get(key(ni, nj)))) return true;
        }
        return false;
    }
    /** Like touches, but only through a lot of yours already grown to 16×16. */
    boolean touchesWhole(UUID u, long k) {
        int i = ki(k), j = kj(k);
        for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int ni = i + dd[0], nj = j + dd[1];
            if (Math.floorDiv(ni, PER) != Math.floorDiv(i, PER) || Math.floorDiv(nj, PER) != Math.floorDiv(j, PER)) continue;
            long nk = key(ni, nj);
            if (u.equals(lots.get(nk)) && areaOf(lvl(nk)) >= LOT) return true;
        }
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
            d.lotLevel.remove(k); d.lotBox.remove(k); d.kept.remove(k);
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

    /** Any diamonds you carry first, then (0.60) the ones in the chests on your lots. */
    static boolean pay(ServerPlayer p, int n) {
        int inv = p.getInventory().countItem(Items.DIAMOND), before = inv + Loot.chestDiamonds(p, true);
        if (n < 0) { Ledger.record(p, "pago", -n, before, before, "rechazado", "monto negativo"); return false; }
        if (before < n) { Ledger.record(p, "pago", -n, before, before, "rechazado", "no alcanza"); return false; }
        Loot.spent(p, n);
        int fromInv = Math.min(inv, n);
        int took = fromInv > 0 ? p.getInventory().clearOrCountMatchingItems(st -> st.is(Items.DIAMOND), fromInv, p.inventoryMenu.getCraftSlots()) : 0;
        if (n > took) took += Loot.takeChests(p, n - took);
        Ledger.record(p, "pago", -n, before, before - took, took == n ? "ok" : "incompleto", took == n ? "encima y cofres" : "se cobraron " + took + " de " + n);
        if (took != n) Audit.alert(p, 3, "cobro-incompleto", "se cobraron " + took + " de " + n + " diamantes");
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
                .filter(e -> name(s, e.getKey()).equalsIgnoreCase(arg) && d.lets(s, e.getKey(), p.getUUID()))
                .findFirst().ifPresentOrElse(e -> tp(p, e.getKey(), e.getValue()), () -> no(p, "No tenés invitación a esa parcela."));
            case NetworkMod.UPGRADE -> levelUp(p, false);
            case NetworkMod.OPEN -> {   // INVITADOS: NADIE / SOLO AMIGOS / TODOS; whoever is not let in any more goes out to the street now
                if (!d.homes.containsKey(p.getUUID())) { no(p, "Primero comprá tu parcela."); return; }
                int o = Math.max(0, Math.min(2, arg.isEmpty() ? 1 : arg.charAt(0) - '0'));
                d.open.put(p.getUUID(), o); d.setDirty();
                msg(p, o == 0 ? "Tu casa: no entra nadie." : o == 1 ? "Tu casa: entran tus amigos y tus invitados." : "Tu casa: entra cualquiera.");
                for (ServerPlayer t : s.getPlayerList().getPlayers()) out(t, false);
            }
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
        if (city(k)) { no(p, central(k) ? "Ese lote es del centro de la ciudad: no se vende." : "Por ahí pasa una avenida: no se vende."); return; }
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
            if (!(!forClan && Rooms.takeParcel(p)) && !pay(p, HOME_PRICE)) { no(p, "Tu parcela cuesta " + HOME_PRICE + " diamantes. Tenés " + (p.getInventory().countItem(Items.DIAMOND) + Loot.chestDiamonds(p, false)) + ": te faltan " + (HOME_PRICE - p.getInventory().countItem(Items.DIAMOND)) + ". Salen de EL POZO."); return; }
            d.lots.put(k, buyer); d.homes.put(buyer, k);
            d.start(k, sx, sz);
            if (forClan) d.clanOwners.put(buyer, Social.get(s).memberOf.get(p.getUUID()));
            d.setDirty();
            floor(l, k, true);
            Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 1.1f);
            msg(p, forClan ? "¡Parcela del clan! Todos los del clan construyen adentro del cuadrado." : "¡Es tuya! Construí adentro del cuadrado amarillo; agrandalo a 12×12 por " + upCost(1) + " diamantes guardados.");
            Net.send(p, "claimed", Map.of("house", 0, "i", ki(k), "j", kj(k)));
            if (forClan) {
                Social.Clan c = Social.get(s).clanOf(p.getUUID());
                if (c != null) for (UUID m : c.members) { ServerPlayer t = s.getPlayerList().getPlayer(m); if (t != null && t != p) Fx.toast(t, c.color, "CLAN · PARCELA", p.getGameProfile().getName() + " compró la parcela del clan|Construí con ellos: M → mapa."); }
            }
            refreshAll(s);
            return;
        }
        if (owner != null && owns(s, p.getUUID(), owner)) { no(p, "Ese lote ya es tuyo."); return; }
        // 0.68.2: a free lot can be anywhere (a separate piece of land); taking a neighbour's still needs yours beside it, grown
        if (owner != null && !d.touches(buyer, k)) { no(p, "Para crecer, el lote tiene que estar pegado a tu parcela."); return; }
        if (owner != null && !d.touchesWhole(buyer, k)) { no(p, "Primero agrandá el lote de al lado a 16×16: recién ahí podés sumar el vecino."); return; }
        if (CITY.equals(owner) || owner != null && d.clanOwners.containsKey(owner)) { no(p, "Ese lote no se vende."); return; }
        if (!pay(p, LOT_PRICE)) { no(p, "Sumar un lote cuesta " + LOT_PRICE + " diamantes. Tenés " + (p.getInventory().countItem(Items.DIAMOND) + Loot.chestDiamonds(p, false)) + "."); return; }   // as many lots as you can pay for
        if (owner != null) {   // a neighbour: their whole build moves to a free lot nearby
            d.relocate(l, k, owner);
            ServerPlayer o = s.getPlayerList().getPlayer(owner);
            if (o != null) Fx.toast(o, Fx.YELLOW, "TU CASA", p.getGameProfile().getName() + " agrandó su casa: la tuya se mudó entera a un lote vecino. Mirala en el mapa [M].");
            msg(p, "Le hiciste lugar: la casa de " + name(s, owner) + " se mudó a otro lote.");
        }
        d.lots.put(k, buyer);
        d.start(k, sx, sz);
        d.setDirty();
        floor(l, k, true);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 1.1f);
        msg(p, "Ya tenés " + d.lotsOf(buyer) + " lotes. Este arranca en 8×8" + (d.touches(buyer, k) ? ": cuando dos lotes vecinos están completos (16×16), quedan unidos." : ". Es un terreno aparte: lo ves en el mapa [M]."));
        refreshAll(s);
    }

    /** Somebody's parcel changed: everyone in the city gets fresh outlines (and the map, if it's open). */
    static void refreshAll(MinecraftServer s) {
        ServerLevel l = s.getLevel(WORLD);
        for (ServerPlayer o : s.getPlayerList().getPlayers()) { sync(o); if (l != null && o.level() == l) lotMap(o); Net.send(o, "cityDirty", Map.of()); }
    }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    /** Every lot is lawn; owned or not, the outlines are drawn by the client. (A lot sold with a house on it keeps its ground as it is.) */
    static void floor(ServerLevel l, long k, boolean owned) {
        if (l == null) return;
        Plots d = get(l.getServer());
        int x = lotX(ki(k)), z = lotZ(kj(k));
        if (!d.kept.contains(k)) for (int a = 0; a < LOT; a++) for (int c = 0; c < LOT; c++) set(l, x + a, GROUND, z + c, Blocks.GRASS_BLOCK.defaultBlockState());
        int[] sp = signSpot(k);
        for (BlockPos at : new BlockPos[]{new BlockPos(x + LOT / 2, GROUND + 1, z + 1), new BlockPos(x + sp[0], GROUND + 1, z + sp[1])})   // where the sign used to stand, and where it stands now
            if (l.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.SignBlockEntity be && be.getFrontText().getMessage(0, false).getString().equals("EN VENTA")) set(l, at.getX(), at.getY(), at.getZ(), Blocks.AIR.defaultBlockState());
        if (!owned) saleSign(l, k);
    }

    /**
     * Where a lot's EN VENTA sign stands and which way it looks: on the edge that gives to a street, looking at the
     * street; the four lots in the middle of a block have no street, so theirs looks towards the nearer one.
     * {x in the lot, z in the lot, sign rotation}
     */
    static int[] signSpot(long k) {
        int li = Math.floorMod(ki(k), PER), lj = Math.floorMod(kj(k), PER);
        if (lj == 0) return new int[]{LOT / 2, 0, 8};             // the street is to the north
        if (lj == PER - 1) return new int[]{LOT / 2, LOT - 1, 0};
        if (li == 0) return new int[]{0, LOT / 2, 4};
        if (li == PER - 1) return new int[]{LOT - 1, LOT / 2, 12};
        return lj == 1 ? new int[]{LOT / 2, 0, 8} : new int[]{LOT / 2, LOT - 1, 0};
    }

    /** The sign of a lot for sale, on its street side (a step along the edge if something already stands there). */
    static void saleSign(ServerLevel l, long k) {
        int x = lotX(ki(k)), z = lotZ(kj(k));
        int[] sp = signSpot(k);
        boolean alongX = sp[2] == 8 || sp[2] == 0;
        for (int step : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4}) {
            BlockPos at = new BlockPos(x + sp[0] + (alongX ? step : 0), GROUND + 1, z + sp[1] + (alongX ? 0 : step));
            if (!l.getBlockState(at).isAir()) continue;
            sign(l, at, sp[2], net.minecraft.world.item.DyeColor.YELLOW, "EN VENTA", LOT_PRICE + " DIAMANTES", "", "MAPA [M]");
            return;
        }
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
                    if (bp.getX() < x || bp.getX() >= x + LOT || bp.getZ() < z || bp.getZ() >= z + LOT || !seen.add(bp) || !(be.getValue() instanceof net.minecraft.world.Container c) || c.getContainerSize() == 0) continue;
                    each.accept(c);
                }
        }
    }

    /**
     * One of your lots block by block, for MI CASA's 3D view: its blocks from the ground up (runs of state ids: x, then z,
     * then y), every container on it with what it holds, and a few numbers. Sent when the page asks for it.
     */
    static void houseView(ServerPlayer p, int n) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        ServerLevel l = s.getLevel(WORLD);
        UUID me = p.getUUID();
        List<Long> mine = new ArrayList<>();
        for (var en : d.lots.entrySet()) if (en.getValue().equals(me)) mine.add(en.getKey());
        java.util.Collections.sort(mine);
        Long home = d.homes.get(me);
        if (home != null && mine.remove(home)) mine.add(0, home);   // your house first, then the lots you added
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lots", mine.size());
        if (l == null || mine.isEmpty()) { Net.send(p, "houseView", out); return; }
        n = Math.floorMod(n, mine.size());
        out.putAll(lotView(l, me, mine.get(n), true));
        out.put("n", n);
        Net.send(p, "houseView", out);
    }

    /** One lot as HouseView draws it: its blocks in runs, its stickers, and (only for its owner) its chests with what they hold. A double chest is one. */
    static Map<String, Object> lotView(ServerLevel l, UUID me, long k, boolean withChests) {
        Plots d = get(l.getServer());
        Map<String, Object> out = new LinkedHashMap<>();
        int x0 = lotX(ki(k)), z0 = lotZ(kj(k)), lvl = d.lvl(k);
        int[] q = d.square(me, k);
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        int top = GROUND;
        find:
        for (int y = GROUND + 48; y > GROUND; y--) for (int z = 0; z < LOT; z++) for (int x = 0; x < LOT; x++)
            if (!l.getBlockState(bp.set(x0 + x, y, z0 + z)).isAir()) { top = y; break find; }
        List<Integer> runs = new ArrayList<>();
        int last = -1, count = 0, built = 0;
        for (int y = GROUND; y <= top; y++) for (int z = 0; z < LOT; z++) for (int x = 0; x < LOT; x++) {
            net.minecraft.world.level.block.state.BlockState st = l.getBlockState(bp.set(x0 + x, y, z0 + z));
            int id = st.isAir() ? 0 : net.minecraft.world.level.block.Block.getId(st);
            if (y > GROUND && id != 0) built++;
            if (id == last) count++;
            else { if (count > 0) { runs.add(last); runs.add(count); } last = id; count = 1; }
        }
        if (count > 0) { runs.add(last); runs.add(count); }
        // the containers: a double chest's two halves are one chest (its right half answers, with what both hold)
        Map<Long, Object[]> found = new LinkedHashMap<>();   // place -> {where, block, slots, used, totals by item}
        for (int cx = x0 >> 4; cx <= (x0 + LOT - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + LOT - 1) >> 4; cz++)
            for (var be : l.getChunk(cx, cz).getBlockEntities().entrySet()) {
                BlockPos c = be.getKey();
                if (found.size() >= 64 || c.getX() < x0 || c.getX() >= x0 + LOT || c.getZ() < z0 || c.getZ() >= z0 + LOT || c.getY() < GROUND || c.getY() > top
                    || !(be.getValue() instanceof net.minecraft.world.Container ct) || ct.getContainerSize() == 0) continue;
                BlockPos at = Stickers.canon(l, c);
                Object[] e = found.computeIfAbsent(at.asLong(), kk -> new Object[]{at, l.getBlockState(at).getBlock(), 0, 0, new HashMap<String, Integer>()});
                e[2] = (Integer) e[2] + ct.getContainerSize();
                @SuppressWarnings("unchecked") Map<String, Integer> sum = (Map<String, Integer>) e[4];
                for (int i = 0; i < ct.getContainerSize(); i++) {
                    ItemStack st = ct.getItem(i);
                    if (st.isEmpty()) continue;
                    sum.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), st.getCount(), Integer::sum);
                    e[3] = (Integer) e[3] + 1;
                }
            }
        List<Object> chests = new ArrayList<>();
        int stored = 0;
        for (Object[] e : found.values()) {
            @SuppressWarnings("unchecked") Map<String, Integer> sum = (Map<String, Integer>) e[4];
            int total = sum.values().stream().mapToInt(Integer::intValue).sum();
            stored += total;
            if (!withChests) continue;   // (someone else's house: its chests are not shown)
            BlockPos c = (BlockPos) e[0];
            List<Object> items = new ArrayList<>();
            sum.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(60).forEach(en -> items.add(List.of(en.getKey(), en.getValue())));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("x", c.getX() - x0); m.put("y", c.getY() - GROUND); m.put("z", c.getZ() - z0);
            m.put("b", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey((net.minecraft.world.level.block.Block) e[1]).toString());
            m.put("slots", e[2]); m.put("used", e[3]); m.put("n", total); m.put("items", items);
            chests.add(m);
        }
        out.put("i", ki(k)); out.put("j", kj(k)); out.put("lvl", lvl); out.put("area", q[2]); out.put("mx", q[0]); out.put("mz", q[1]);
        out.put("x0", x0); out.put("z0", z0); out.put("g", GROUND);
        out.put("h", top - GROUND + 1); out.put("runs", runs); out.put("chests", chests); out.put("built", built); out.put("stored", stored);
        out.put("paid", paidFor(lvl)); out.put("sell", sellValue(lvl));
        List<Object> sts = new ArrayList<>();   // the stickers and charms on its blocks: the house in CASA as it is in the world
        Stickers sd = Stickers.get(l.getServer());
        java.util.Set<Long> ks = new java.util.HashSet<>(sd.at(l).keySet()); ks.addAll(sd.dblAt(l).keySet());
        for (long sk : ks) {
            BlockPos c = BlockPos.of(sk);
            if (c.getX() < x0 || c.getX() >= x0 + LOT || c.getZ() < z0 || c.getZ() >= z0 + LOT || c.getY() < GROUND || c.getY() > top || sts.size() >= 200) continue;
            ListTag own = sd.at(l).get(sk), dl = sd.dblAt(l).get(sk);
            sts.add(Map.of("x", c.getX() - x0, "y", c.getY() - GROUND, "z", c.getZ() - z0, "l", Stickers.plain(own == null ? new ListTag() : own), "d", Stickers.plain(dl == null ? new ListTag() : dl)));
        }
        out.put("st", sts);
        return out;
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
        List<Object> out = new ArrayList<>();
        containers(p, c -> {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (st.isEmpty()) continue;
                boolean own = st.getMaxStackSize() == 1 || st.isDamaged() || st.has(DataComponents.CUSTOM_DATA) || st.isEnchanted();   // one of a kind (worn, personalised, a cosmetic): shown as it is
                if (own && out.size() < 60) out.add(List.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), st.getCount(), st.save(p.registryAccess()).toString()));
                else sum.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), st.getCount(), Integer::sum);
            }
        });
        sum.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(117).forEach(e -> out.add(List.of(e.getKey(), e.getValue())));
        return out;
    }

    /** The home lot as blocks, for the turning model on the PC: a palette of block-state ids, and for each block that
     *  shows its position and palette index in base 36 (3 + 2 characters). */
    /** Your home lot as a little model, and (0.61.4) up to three more of your lots, for INICIO to turn through. */
    static Map<String, Object> houseModel(ServerPlayer p) {
        Plots d = get(p.server);
        Long home = d.homes.get(p.getUUID());
        Map<String, Object> first = home == null ? Map.of() : lotModel(p, home);
        if (first.isEmpty()) return first;
        List<Object> more = new ArrayList<>();
        for (var en : d.lots.entrySet()) if (p.getUUID().equals(en.getValue()) && !en.getKey().equals(home) && more.size() < 3) { var m = lotModel(p, en.getKey()); if (!m.isEmpty() && !"".equals(m.get("blocks"))) more.add(m); }
        Map<String, Object> out = new java.util.HashMap<>(first);
        out.put("more", more);
        return out;
    }

    static Map<String, Object> lotModel(ServerPlayer p, long home) {
        ServerLevel l = p.server.getLevel(WORLD);
        if (l == null) return Map.of();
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
            if (lots.containsKey(k) || city(k)) continue;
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
        Integer lv = lotLevel.remove(from), box = lotBox.remove(from);   // the lot's size goes with the house
        if (lv != null) lotLevel.put(to, lv); else lotLevel.remove(to);
        if (box != null) lotBox.put(to, box); else lotBox.remove(to);
        kept.remove(to);
        if (Long.valueOf(from).equals(homes.get(owner))) homes.put(owner, to);
        setDirty();
        return to;
    }

    // ------------------------------------------------------------------ 0.70: the avenues go where some blocks were

    /** Lots being moved {from, to}, one a tick; the chunks kept loaded for them; what runs once they are all done. */
    static final java.util.ArrayDeque<long[]> MOVES = new java.util.ArrayDeque<>();
    static final Set<Long> FORCED = new HashSet<>();
    static Runnable afterMoves;

    /** A block that can take one moved out of an avenue: in the city, not the city's own, with nothing owned or kept on it. */
    static boolean free(int bi, int bj, Set<Long> busy) { return Math.abs(bi) <= R && Math.abs(bj) <= R && !cityBlock(bi, bj) && !busy.contains(key(bi, bj)); }

    /** Where an avenue's block goes: one block further out along its avenue and one away from it; if that one is taken or off the city, the nearest free one. */
    static int[] blockTarget(int bi, int bj, Set<Long> busy) {
        int ti = bi, tj = bj;
        switch (CityPlan.wayOfBlock(bi, bj)) {
            case 0 -> { ti = bi == -1 ? -2 : 1; tj = bj - 1; }
            case 2 -> { ti = bi == -1 ? -2 : 1; tj = bj + 1; }
            case 1 -> { ti = bi + 1; tj = bj == -1 ? -2 : 1; }
            case 3 -> { ti = bi - 1; tj = bj == -1 ? -2 : 1; }
            default -> { }
        }
        if (free(ti, tj, busy)) return new int[]{ti, tj};
        for (int r = 1; r <= 2 * R; r++) for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++)
            if (Math.max(Math.abs(a), Math.abs(b)) == r && free(bi + a, bj + b, busy)) return new int[]{bi + a, bj + b};
        return null;
    }

    /**
     * Once (0.70): every block of the avenues with something on it (a lot owned, or sold with its house on it) goes whole
     * to a free block, every lot where it was in it: houses, chests and what is in them, frames, paintings, stickers,
     * chest looks. Kept across a restart until done. Then `after` (the avenues' build) runs.
     */
    static void planMoves(ServerLevel l, Runnable after) {
        Plots d = get(l.getServer());
        if (d.moving.isEmpty()) {
            Set<Long> busy = new HashSet<>();
            for (long k : d.lots.keySet()) busy.add(key(Math.floorDiv(ki(k), PER), Math.floorDiv(kj(k), PER)));
            for (long k : d.kept) busy.add(key(Math.floorDiv(ki(k), PER), Math.floorDiv(kj(k), PER)));
            for (long b : new java.util.TreeSet<>(busy)) {
                int bi = ki(b), bj = kj(b);
                if (!cityBlock(bi, bj) || centralBlock(bi, bj)) continue;
                int[] t = blockTarget(bi, bj, busy);
                if (t == null) { NetworkMod.LOG.error("0.70: no free block for block {},{}: its lots stay", bi, bj); continue; }
                busy.add(key(t[0], t[1]));
                for (int i = 0; i < PER; i++) for (int j = 0; j < PER; j++) d.moving.add(new long[]{key(bi * PER + i, bj * PER + j), key(t[0] * PER + i, t[1] * PER + j)});
                NetworkMod.LOG.info("0.70: block {},{} moves whole to {},{}", bi, bj, t[0], t[1]);
            }
            d.setDirty();
        }
        MOVES.clear();
        MOVES.addAll(d.moving);
        for (long[] m : d.moving) for (long k : m) {
            int x0 = lotX(ki(k)), z0 = lotZ(kj(k));
            for (int cx = x0 >> 4; cx <= (x0 + LOT - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + LOT - 1) >> 4; cz++)
                if (FORCED.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) l.setChunkForced(cx, cz, true);
        }
        afterMoves = after;
        if (MOVES.isEmpty()) finishMoves(l);
    }

    /** Its chunks are in, with what stands in them (frames, paintings, stands come in a little after the blocks). */
    static boolean loaded(ServerLevel l, long k) {
        int x0 = lotX(ki(k)), z0 = lotZ(kj(k));
        for (int cx = x0 >> 4; cx <= (x0 + LOT - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + LOT - 1) >> 4; cz++)
            if (!l.hasChunk(cx, cz) || !l.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    /** A tick: the next lot, once both places are loaded. */
    static void moving(ServerLevel l) {
        if (MOVES.isEmpty()) return;
        long[] m = MOVES.peek();
        if (!loaded(l, m[0]) || !loaded(l, m[1])) return;
        MOVES.poll();
        Plots d = get(l.getServer());
        try { d.moveLot(l, m[0], m[1]); } catch (Exception ex) { NetworkMod.LOG.error("0.70: moving lot {} failed", m[0], ex); }
        d.moving.removeIf(x -> x[0] == m[0] && x[1] == m[1]);
        d.setDirty();
        if (MOVES.isEmpty()) finishMoves(l);
    }

    static void finishMoves(ServerLevel l) {
        for (long c : FORCED) l.setChunkForced(net.minecraft.world.level.ChunkPos.getX(c), net.minecraft.world.level.ChunkPos.getZ(c), false);
        FORCED.clear();
        Runnable a = afterMoves;
        afterMoves = null;
        if (a != null) a.run();
        Plots d = get(l.getServer());
        for (ServerPlayer p : l.getServer().getPlayerList().getPlayers())
            if (d.moved.remove(p.getUUID()) | d.moved.remove(clanOf(p.server, p.getUUID()))) { d.setDirty(); movedToast(p); }
        refreshAll(l.getServer());
    }

    static void movedToast(ServerPlayer p) {
        Fx.toast(p, Fx.YELLOW, "TU CASA SE MUDÓ", "ENTERA, CON TODO ADENTRO|Por donde estaba pasa una avenida nueva: tu manzana se corrió una más afuera. Mirala en el mapa [M].");
    }

    /**
     * Lot `from` onto lot `to`, as it is: blocks from under the ground up to the highest thing on it, what is in its
     * chests, its frames, paintings and stands (and whoever is standing there), its stickers and chest looks; then `from`
     * is left as lawn and its owner, size and house go with it.
     */
    void moveLot(ServerLevel l, long from, long to) {
        ensureBuilt(l, to);
        int fx = lotX(ki(from)), fz = lotZ(kj(from)), tx = lotX(ki(to)), tz = lotZ(kj(to)), ox = tx - fx, oz = tz - fz;
        int top = GROUND + 1;
        for (int a = 0; a < LOT; a++) for (int c = 0; c < LOT; c++) {
            top = Math.max(top, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, fx + a, fz + c));
            top = Math.max(top, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, tx + a, tz + c));
        }
        var reg = l.registryAccess();
        BlockPos.MutableBlockPos a = new BlockPos.MutableBlockPos(), b = new BlockPos.MutableBlockPos();
        for (int y = GROUND - 8; y <= top; y++) for (int dx = 0; dx < LOT; dx++) for (int dz = 0; dz < LOT; dz++) {
            a.set(fx + dx, y, fz + dz); b.set(tx + dx, y, tz + dz);
            var old = l.getBlockEntity(b);
            if (old != null) net.minecraft.world.Clearable.tryClear(old);   // (nothing of the empty lot's drops)
            l.setBlock(b, l.getBlockState(a), 2 | 16);
            var be = l.getBlockEntity(a);
            if (be != null) {
                var tag = be.saveWithFullMetadata(reg);
                var nb = l.getBlockEntity(b);
                if (nb != null) { nb.loadWithComponents(tag, reg); nb.setChanged(); }
            }
        }
        for (var e : l.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(fx, GROUND - 8, fz, fx + LOT, top + 3, fz + LOT), en -> en.getVehicle() == null))
            e.teleportTo(e.getX() + ox, e.getY(), e.getZ() + oz);
        final int topY = top;
        java.util.function.Consumer<Map<Long, ?>> shift = m -> {
            @SuppressWarnings("unchecked") Map<Long, Object> mm = (Map<Long, Object>) m;
            for (Long k : List.copyOf(mm.keySet())) {
                BlockPos p = BlockPos.of(k);
                if (p.getX() >= fx && p.getX() < fx + LOT && p.getZ() >= fz && p.getZ() < fz + LOT && p.getY() >= GROUND - 8 && p.getY() <= topY) mm.put(p.offset(ox, 0, oz).asLong(), mm.remove(k));
            }
        };
        ChestLooks cl = ChestLooks.get(l.getServer());
        shift.accept(cl.at(l)); cl.setDirty();
        Stickers st = Stickers.get(l.getServer());
        shift.accept(st.at(l)); shift.accept(st.dblAt(l)); st.setDirty();
        for (int y = top; y >= GROUND - 8; y--) for (int dx = 0; dx < LOT; dx++) for (int dz = 0; dz < LOT; dz++) {
            a.set(fx + dx, y, fz + dz);
            var be = l.getBlockEntity(a);
            if (be != null) net.minecraft.world.Clearable.tryClear(be);   // empty containers first so nothing drops
            l.setBlock(a, y == GROUND ? Blocks.GRASS_BLOCK.defaultBlockState() : y < GROUND ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        UUID owner = lots.remove(from);
        if (owner != null) { lots.put(to, owner); moved.add(owner); }
        Integer lv = lotLevel.remove(from), box = lotBox.remove(from), hn = houses.remove(from);
        if (lv != null) lotLevel.put(to, lv);
        if (box != null) lotBox.put(to, box);
        if (hn != null) houses.put(to, hn);
        if (kept.remove(from)) kept.add(to);
        for (var en : homes.entrySet()) if (en.getValue() == from) en.setValue(to);
        setDirty();
    }

    /** The lot MEJORAR would grow: the one asked for; else the one you stand on if it is yours; else the house; else your smallest lot that is not whole. */
    Long upTarget(ServerPlayer p, UUID u, Long want) {
        if (want != null) return u.equals(lots.get(want)) && lvl(want) < LOT_MAX ? want : null;
        Long here = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;
        if (here != null && u.equals(lots.get(here)) && lvl(here) < LOT_MAX) return here;
        Long home = homes.get(u), best = null;
        if (home != null && lvl(home) < LOT_MAX) return home;
        for (var en : lots.entrySet()) {
            long k = en.getKey();
            if (en.getValue().equals(u) && lvl(k) < LOT_MAX && (best == null || lvl(k) < lvl(best) || lvl(k) == lvl(best) && k < best)) best = k;
        }
        return best;
    }

    static void levelUp(ServerPlayer p, boolean clan) { levelUp(p, clan, null); }

    /** A lot's next size (8×8 → 12×12 → 16×16): saved diamonds only, 8 and then 16. From anywhere in NETWORK. */
    static void levelUp(ServerPlayer p, boolean clan, Long want) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID u = clan ? clanOf(s, p.getUUID()) : p.getUUID();
        if (u == null) { no(p, "No estás en un clan."); return; }
        if (!d.homes.containsKey(u)) { no(p, clan ? "Tu clan todavía no tiene parcela." : "Primero comprá tu parcela en el mapa [M]."); return; }
        if (Loot.inPozo(p.level())) { no(p, "Agrandá desde NETWORK: la ciudad o tu PC."); return; }
        Long k = d.upTarget(p, u, want);
        if (k == null) { no(p, want != null ? "Ese lote ya está completo (16×16)." : "Todos tus lotes están completos. Para crecer, sumá un lote vecino: " + LOT_PRICE + " diamantes."); return; }
        int lv = d.lvl(k), cost = upCost(lv), from = areaOf(lv), to = areaOf(lv + 1);
        if (!Loot.paySafe(p, cost)) { no(p, "Agrandar a " + to + "×" + to + " cuesta " + cost + " diamantes guardados. Tenés " + Loot.safeDiamonds(p) + ": te faltan " + (cost - Loot.safeDiamonds(p)) + "."); return; }
        d.grow(k);
        d.setDirty();
        // the border of the square grows outward: sparks along the new edge for everyone around
        ServerLevel l = s.getLevel(WORLD);
        if (l != null) {
            int[] q = d.square(u, k);
            int x0 = lotX(ki(k)) + q[0], z0 = lotZ(kj(k)) + q[1];
            for (int t = 0; t < q[2]; t++) for (int[] c : new int[][]{{t, 0}, {t, q[2] - 1}, {0, t}, {q[2] - 1, t}})
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.WAX_ON, x0 + c[0] + 0.5, GROUND + 1.2, z0 + c[1] + 0.5, 3, 0.2, 0.3, 0.2, 0.02);
        }
        if (p.level() == l) Fx.burst(p, net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING, 60);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.9f, 0.8f);
        Net.send(p, "grow", Map.of("i", ki(k), "j", kj(k), "from", from, "to", to, "level", lv + 1));
        Fx.toast(p, Fx.YELLOW, (clan ? "LOTE DEL CLAN" : "LOTE AGRANDADO") + " · " + to + "×" + to,
            lv + 1 < LOT_MAX ? "El que sigue es todo el lote (16×16): " + upCost(lv + 1) + " diamantes guardados." : "Ya es todo el lote.|Con otro lote completo al lado quedan unidos.");
        refreshAll(s);
    }

    /** n diamonds that are already safe, into the inventory (on the floor if it is full). */
    static void giveSafe(ServerPlayer p, int n) {
        int before = Loot.safeDiamonds(p);
        Ledger.record(p, "venta-lote", n, before, before + n, "ok", "devolución por vender un lote");
        for (int left = n; left > 0; left -= 64) {
            ItemStack st = new ItemStack(Items.DIAMOND, Math.min(64, left));
            Loot.mark(st, Loot.SAFE, Loot.RISK);
            if (!p.getInventory().add(st)) p.drop(st, false);
        }
    }

    /**
     * Selling a lot: a quarter of what it cost (the lot and its sizes) comes back as saved diamonds. What is built on
     * it stays there for whoever buys it next; the lot itself goes back to the first size. Selling the house's own lot
     * makes another of your lots the house, or leaves you without one.
     */
    static void sell(ServerPlayer p, long k, boolean clan) {
        MinecraftServer s = p.server;
        Plots d = get(s);
        UUID u = clan ? clanOf(s, p.getUUID()) : p.getUUID();
        if (u == null || !u.equals(d.lots.get(k))) { no(p, "Ese lote no es tuyo."); return; }
        if (clan) { Social.Clan c = Social.get(s).clanOf(p.getUUID()); if (c == null || !p.getUUID().equals(c.owner)) { no(p, "Los lotes del clan los vende quien lo fundó."); return; } }
        if (Loot.inPozo(p.level())) { no(p, "Vendé desde NETWORK: la ciudad o tu PC."); return; }
        int lv = d.lvl(k), back = sellValue(lv);
        d.lots.remove(k); d.lotLevel.remove(k); d.lotBox.remove(k);
        d.kept.add(k);
        if (Long.valueOf(k).equals(d.homes.get(u))) {
            Long next = null;
            for (var en : d.lots.entrySet()) if (en.getValue().equals(u) && (next == null || d.lvl(en.getKey()) > d.lvl(next))) next = en.getKey();
            if (next != null) d.homes.put(u, next); else { d.homes.remove(u); d.spot.remove(u); if (clan) d.clanOwners.remove(u); }
        }
        d.setDirty();
        giveSafe(p, back);
        ServerLevel l = s.getLevel(WORLD);
        if (l != null) saleSign(l, k);
        Fx.sound(p, net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f, 0.7f);
        Fx.toast(p, Fx.CYAN, "LOTE VENDIDO", "+" + back + " DIAMANTES GUARDADOS|Lo construido queda para quien lo compre." + (d.homes.containsKey(u) ? "" : " Te quedaste sin casa: elegí otra en el mapa [M]."));
        refreshAll(s);
    }

    /** The city is there from the start: streets and every lot for sale around the centre. */
    static void prefill(ServerLevel l) {
        Plots d = get(l.getServer());
        if (d.streets < 5) { d.builtBlocks.clear(); d.streets = 5; d.setDirty(); }   // the streets (or the sale signs) changed: lay them again
        for (int bi = -R; bi <= R; bi++) for (int bj = -R; bj <= R; bj++) {
            if (cityBlock(bi, bj)) continue;
            int fbi = bi, fbj = bj;
            Lobby.PENDING.add(() -> d.ensureBuilt(l, key(fbi * PER, fbj * PER)));
        }
    }

    /** Streets around a city block: dark sidewalks, black asphalt with a grey dashed line, warm lamps. Built once per block. */
    void ensureBuilt(ServerLevel l, long lot) {
        if (l == null) return;
        int bi = Math.floorDiv(ki(lot), PER), bj = Math.floorDiv(kj(lot), PER);
        if (cityBlock(bi, bj)) return;   // the centre and the avenues are CityPlan's
        long bk = key(bi, bj);
        if (!builtBlocks.add(bk)) return;
        setDirty();
        street(l, bi, bj);
        for (int i = 0; i < PER; i++) for (int j = 0; j < PER; j++) { long k = key(bi * PER + i, bj * PER + j); if (!lots.containsKey(k)) floor(l, k, false); }
    }

    /** The streets of one city block, the same on both sides: a sidewalk with lamps each side, the dashed line in the middle. Holes underneath are filled. */
    void street(ServerLevel l, int bi, int bj) {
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
            else if ((across == 3 || across == 4) && Math.floorMod(along, 6) < 3) st = Blocks.GRAY_CONCRETE.defaultBlockState();
            else st = Blocks.BLACK_CONCRETE.defaultBlockState();
            if (!(sa && sc) && (across == 2 || across == ROAD - 3) && (along <= 1 || along >= PER * LOT - 2)) st = Blocks.WHITE_CONCRETE.defaultBlockState();   // zebra crossing
            set(l, x, GROUND, z, st);
            for (int y = GROUND - 3; y < GROUND; y++) if (l.getBlockState(new BlockPos(x, y, z)).isAir()) set(l, x, y, z, Blocks.BLACKSTONE.defaultBlockState());   // (a hole from a blast)
            if (sa && sc && (ra == 0 || ra == ROAD - 1) && (rc == 0 || rc == ROAD - 1)) {   // a neon post on each corner of the crossing
                for (int y = 1; y <= 3; y++) set(l, x, GROUND + y, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                set(l, x, GROUND + 4, z, ((bi + bj & 1) == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.OCHRE_FROGLIGHT).defaultBlockState());
            }
            if (sa && sc && ra == 1 && rc == 0) sign(l, new BlockPos(x, GROUND + 1, z), 8, net.minecraft.world.item.DyeColor.WHITE, "", "AV " + (bi + R + 1), "CALLE " + (bj + R + 1), "");
            if (!(sa && sc) && (across == 1 || across == ROAD - 2) && Math.floorMod(along, 16) == 8) {
                for (int y = 1; y <= 3; y++) set(l, x, GROUND + y, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                set(l, x, GROUND + 4, z, Blocks.LANTERN.defaultBlockState());
            }
        }
    }

    /** 0.60.6: the streets already built are redone (symmetric, and mended), one block of the city a second. */
    static final java.util.ArrayDeque<Long> RESTREET = new java.util.ArrayDeque<>();
    @SubscribeEvent
    public static void restreet(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (RESTREET.isEmpty() || e.getServer().getTickCount() % 20 != 0) return;
        long bk = RESTREET.poll();
        get(e.getServer()).street(e.getServer().getLevel(WORLD), ki(bk), kj(bk));
    }

    /** A blast in the city breaks only the lot it went off in, above the ground: never the street, the ground, the centre or a neighbour. */
    @SubscribeEvent
    public static void blast(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        if (l.dimension() == Lobby.WORLD || l.dimension() == OLD) { e.getAffectedBlocks().clear(); return; }
        if (l.dimension() != WORLD) return;
        Plots d = get(l.getServer());
        Long at = lotAt(BlockPos.containing(e.getExplosion().center()));
        e.getAffectedBlocks().removeIf(bp -> { Long k = lotAt(bp); return at == null || k == null || !k.equals(at) || city(k) || !d.lots.containsKey(k) || bp.getY() <= GROUND || Apartments.at(bp) != null; });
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
            if (k != null && !city(k)) {
                UUID h = d.lots.get(k);
                boolean home = d.homes.containsKey(me);
                if (h == null) here = NetworkMod.PlotInfo.HERE_BUYABLE;
                else {
                    here = home && !owns(s, me, h) && d.touchesWhole(me, k) && !d.clanOwners.containsKey(h) ? NetworkMod.PlotInfo.HERE_BUYABLE : NetworkMod.PlotInfo.HERE_OWNED;
                    host = d.ownerName(s, h); guestsN = d.guestsOf(h).size(); lim = d.limit(h);
                }
            }
        }
        PacketDistributor.sendToPlayer(p, new NetworkMod.PlotInfo(host, guestsN, lim, my, to, d.lotsOf(me) * 4 + here));
        // progress for the HUD and menus: house level, next cost, the pozo record, and how big the others are
        int[] pr = Loot.get(s).of(me);
        Long homeK = d.homes.get(me);
        Map<String, Object> m = new LinkedHashMap<>();
        Long grows = homeK == null ? null : d.upTarget(p, me, null);   // the lot AGRANDAR would grow from where you are
        Long on = p.level().dimension() == WORLD ? lotAt(p.blockPosition()) : null;
        Long ref = grows != null ? grows : on != null && me.equals(d.lots.get(on)) ? on : homeK;   // the lot these numbers are about
        int lvl = ref == null ? 0 : d.lvl(ref);
        m.put("level", lvl); m.put("next", grows == null ? 0 : upCost(d.lvl(grows)));
        m.put("notebook", Rooms.hasNotebook(p)); m.put("parcelPaid", Rooms.get(s).parcel.contains(me));
        m.put("exp", pr[0]); m.put("secured", pr[1]); m.put("lost", pr[2]); m.put("diamonds", pr[3]); m.put("deaths", pr[4]);
        m.put("lots", d.lotsOf(me)); m.put("size", d.size(me)); m.put("guests", d.limit(me)); m.put("open", d.open(me));
        m.put("house", homeK == null ? -1 : 0);
        m.put("area", ref == null ? 8 : areaOf(lvl)); m.put("nextArea", grows == null ? 0 : areaOf(d.lvl(grows) + 1));
        if (homeK != null) { int[] q = d.square(me, homeK); m.put("hi", ki(homeK)); m.put("hj", kj(homeK)); m.put("mx", q[0]); m.put("mz", q[1]); }
        m.put("safe", Loot.safeDiamonds(p));
        if (clan != null && d.homes.containsKey(clan)) {
            long ck = d.homes.get(clan);
            Long cg = d.upTarget(p, clan, null);
            m.put("clanHome", Map.of("level", d.lvl(ck), "area", areaOf(d.lvl(ck)), "next", cg == null ? 0 : upCost(d.lvl(cg)), "i", ki(ck), "j", kj(ck), "lots", d.lotsOf(clan), "size", d.size(clan)));
        }
        // the ground of every house in the city (blocks), biggest first, for "you vs the others"
        List<Integer> sizes = new ArrayList<>();
        d.homes.forEach((u, k) -> { if (!u.equals(CITY)) sizes.add(d.size(u)); });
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
            m.put("i", ki(k)); m.put("j", kj(k)); m.put("name", d.ownerName(s, u)); m.put("lvl", d.lvl(k));
            m.put("mx", q[0]); m.put("mz", q[1]); m.put("area", q[2]); m.put("lots", d.lotsOf(u)); m.put("size", d.size(u));
            m.put("me", u.equals(me)); m.put("clan", d.clanOwners.containsKey(u)); m.put("ours", u.equals(clan)); m.put("color", d.ownerColor(s, u));
            hs.add(m);
        });
        d.lots.forEach((k, u) -> {
            if (u.equals(CITY) || Long.valueOf(k).equals(d.homes.get(u))) return;
            int[] q = d.square(u, k);
            extra.add(Map.of("i", ki(k), "j", kj(k), "name", d.ownerName(s, u), "me", u.equals(me) || u.equals(clan), "ours", u.equals(clan), "lvl", d.lvl(k), "mx", q[0], "mz", q[1], "area", q[2]));
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("homes", hs); out.put("extra", extra);
        out.put("price", HOME_PRICE); out.put("lotPrice", LOT_PRICE); out.put("r", R);
        out.put("have", p.getInventory().countItem(Items.DIAMOND)); out.put("safe", Loot.safeDiamonds(p));
        out.put("lots", d.lotsOf(me)); out.put("size", d.size(me)); out.put("exp", Loot.get(s).of(me)[0]);
        out.put("op", p.hasPermissions(2));
        List<Object> others = new ArrayList<>();   // your friends and your clan in the city, for the map (nobody else is shown)
        ServerLevel city = s.getLevel(WORLD);
        Social sd = Social.get(s);
        Social.Clan mine = sd.clanOf(me);
        if (city != null) for (ServerPlayer t : city.players()) if (t != p && (sd.friends.getOrDefault(me, java.util.Set.of()).contains(t.getUUID()) || mine != null && mine.members.contains(t.getUUID()))) others.add(List.of(t.getGameProfile().getName(), t.getBlockX(), t.getBlockZ()));
        if (FAKES) for (int i = 0; i < 8; i++) {   // the admin's pretend players, walking in circles around the centre
            double a = s.getTickCount() * 0.004 * (i % 2 == 0 ? 1 : -1) + i * 0.8, r = 30 + i * 22;
            others.add(List.of("Bot" + (i + 1), (int) (CityPlan.CX + Math.cos(a) * r), (int) (CityPlan.CZ + Math.sin(a) * r)));
        }
        out.put("players", others);
        out.put("online", s.getPlayerCount() + (FAKES ? 8 : 0));
        Social.Clan c = Social.get(s).clanOf(me);
        if (c != null) {
            out.put("clanName", c.name); out.put("clanColor", c.color); out.put("clanHas", d.homes.containsKey(clan));
        }
        Net.send(p, "cityMap", out);
    }

    enum Access { NONE, GUEST, OWNER }

    static Access access(Player pl, LevelAccessor la, BlockPos pos) {
        if (!(la instanceof ServerLevel l) || pl instanceof ServerPlayer sp && staff(sp)) return Access.OWNER;
        if (l.dimension() == Lobby.WORLD || l.dimension() == OLD) return Access.GUEST;
        if (l.dimension() != WORLD) return Access.OWNER;
        if (pos.getY() < GROUND - 8) return Access.NONE;   // under the dirt is the city's bedrock layer
        Apartments.Apt apt = Apartments.at(pos);
        boolean boss = "RodSquare_".equalsIgnoreCase(pl.getGameProfile().getName());
        if (apt != null) return boss || Apartments.owner(l.getServer(), apt).equals(pl.getUUID().toString()) ? Access.OWNER : Access.NONE;   // a flat in the towers: its owner's
        int fx = pos.getX() - CityPlan.CX, fz = pos.getZ() - CityPlan.CZ;   // the top flat, with its balcony: the server's owner's (not its floor nor its ceiling)
        if (fx >= 4 && fx <= 67 && fz >= -68 && fz <= -25 && pos.getY() > CityPlan.FLAT_Y && pos.getY() <= CityPlan.FLAT_Y + 5) return boss ? Access.OWNER : Access.NONE;
        Plots d = get(l.getServer());
        Optional<UUID> h = d.hostAt(pos);
        Long lot = lotAt(pos);
        if (h.isEmpty()) return lot == null || city(lot) ? Access.GUEST : Access.NONE;   // streets, the centre and the avenues: seats yes, building no
        Long k = lotAt(pos);
        if (k != null && !d.inArea(h.get(), k, pos)) return Access.NONE;   // outside the house's square until it grows
        if (owns(l.getServer(), pl.getUUID(), h.get())) return Access.OWNER;
        return d.lets(l.getServer(), h.get(), pl.getUUID()) ? Access.GUEST : Access.NONE;
    }

    /** Paintings, frames, armour stands and the like on a lot: only its owner hits them (a painting came off with one blow from the street). */
    @SubscribeEvent
    public static void onHit(net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) {
        var t = e.getTarget();
        if (!(t instanceof net.minecraft.world.entity.LivingEntity) || t instanceof net.minecraft.world.entity.decoration.ArmorStand)
            if (access(e.getEntity(), t.level(), t.blockPosition()) != Access.OWNER) e.setCanceled(true);
    }
    /**
     * And only its owner turns or empties them. Inside a lot: a stranger touches nothing (from the street, a chest
     * minecart or a chest boat was a chest anyone could open); a guest, nothing that holds things or hangs.
     */
    static boolean keepOff(Player pl, net.minecraft.world.entity.Entity t) {
        if (t instanceof Player || pl.isCreative() || t.level().dimension() != WORLD || lotAt(t.blockPosition()) == null) return false;
        Access a = access(pl, t.level(), t.blockPosition());
        if (a == Access.OWNER) return false;
        boolean holds = t instanceof net.minecraft.world.entity.decoration.HangingEntity || t instanceof net.minecraft.world.entity.decoration.ArmorStand
            || t instanceof net.minecraft.world.entity.vehicle.ContainerEntity || t instanceof net.minecraft.world.entity.animal.horse.AbstractChestedHorse || t instanceof net.minecraft.world.Container;
        return a == Access.NONE || holds;
    }
    @SubscribeEvent
    public static void onTouch(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
        if (keepOff(e.getEntity(), e.getTarget())) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL); }
    }
    /** (An armour stand is taken from at a point: its own event.) */
    @SubscribeEvent
    public static void onTouchAt(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific e) {
        if (keepOff(e.getEntity(), e.getTarget())) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL); }
    }
    /** A left click where you may not break: nothing starts (some mods, LittleTiles among them, edit on the click itself, not on the break). */
    @SubscribeEvent
    public static void onPunch(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getEntity().isCreative() || e.getLevel().isClientSide()) return;
        if (access(e.getEntity(), e.getLevel(), e.getPos()) != Access.OWNER) e.setCanceled(true);
    }
    /** Arrows and the like at them, from someone who may not. */
    @SubscribeEvent
    public static void onShot(net.neoforged.neoforge.event.entity.ProjectileImpactEvent e) {
        if (!(e.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult eh) || !(e.getProjectile().getOwner() instanceof Player pl)) return;
        var t = eh.getEntity();
        if ((!(t instanceof net.minecraft.world.entity.LivingEntity) || t instanceof net.minecraft.world.entity.decoration.ArmorStand) && access(pl, t.level(), t.blockPosition()) != Access.OWNER) { e.setCanceled(true); e.getProjectile().discard(); }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (access(e.getPlayer(), e.getLevel(), e.getPos()) != Access.OWNER) { e.setCanceled(true); return; }
        var be = e.getLevel().getBlockEntity(e.getPos());
        if (be != null && be.getPersistentData().hasUUID(CHEST) && !be.getPersistentData().getUUID(CHEST).equals(e.getPlayer().getUUID()) && !e.getPlayer().isCreative()) { e.setCanceled(true); if (e.getPlayer() instanceof ServerPlayer sp) no(sp, "Ese cofre es de " + be.getPersistentData().getString(CHEST + "_name") + "."); }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof Player pl)) return;
        if (access(pl, e.getLevel(), e.getPos()) != Access.OWNER) { e.setCanceled(true); resync(pl, e.getPos()); return; }
        if (pl instanceof ServerPlayer sp && sp.level().dimension() == WORLD && e.getPlacedBlock().hasBlockEntity()) {   // a chest (anything that keeps things) is of whoever put it: on a shared parcel the others do not open it
            BlockPos at = e.getPos().immutable();
            sp.server.tell(new net.minecraft.server.TickTask(sp.server.getTickCount() + 1, () -> {
                var be = sp.level().getBlockEntity(at);
                if (be instanceof net.minecraft.world.Container) { be.getPersistentData().putUUID(CHEST, sp.getUUID()); be.getPersistentData().putString(CHEST + "_name", sp.getGameProfile().getName()); be.setChanged(); }
            }));
        }
    }
    static final String CHEST = "network_owner";

    /** Snow golems leave no snow in the city nor the lobby: carried about in boats they covered everything. */
    @SubscribeEvent
    public static void snow(net.neoforged.neoforge.event.entity.EntityMobGriefingEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.animal.SnowGolem g && (g.level().dimension() == WORLD || g.level().dimension() == Lobby.WORLD)) e.setCanGrief(false);
    }

    /** The snow already left lying in the city and the lobby goes: every 2 s, the top of the ground around each player there. */
    @SubscribeEvent
    public static void thaw(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 40 != 7) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            if (!(p.level() instanceof ServerLevel l) || l.dimension() != WORLD && l.dimension() != Lobby.WORLD) continue;
            int cx = p.blockPosition().getX() >> 4, cz = p.blockPosition().getZ() >> 4;
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
                var ch = l.getChunkSource().getChunkNow(cx + i, cz + j);
                if (ch == null) continue;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    int y = ch.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
                    BlockPos bp = new BlockPos((cx + i) * 16 + x, y, (cz + j) * 16 + z);
                    if (ch.getBlockState(bp).is(net.minecraft.world.level.block.Blocks.SNOW)) l.setBlock(bp, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Water and lava stay where they were poured: out of a lot only into another of the same owner, never onto the street (cobblestone was cast over one). */
    public static boolean flows(LevelAccessor la, BlockPos from, BlockPos to) {
        if (!(la instanceof ServerLevel l) || l.dimension() != WORLD) return true;
        Long a = lotAt(from), b = lotAt(to);
        if (java.util.Objects.equals(a, b)) return true;
        if (a == null || b == null) return false;
        Plots d = get(l.getServer());
        UUID ha = d.lots.get(a);
        return ha != null && ha.equals(d.lots.get(b));
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        Access a = access(e.getEntity(), e.getLevel(), e.getPos());
        var cbe = e.getLevel().dimension() == WORLD ? e.getLevel().getBlockEntity(e.getPos()) : null;
        if (cbe != null && cbe.getPersistentData().hasUUID(CHEST) && !cbe.getPersistentData().getUUID(CHEST).equals(e.getEntity().getUUID()) && !e.getEntity().isCreative()) {
            e.setCanceled(true);
            if (e.getEntity() instanceof ServerPlayer sp && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) no(sp, "Ese cofre es de " + cbe.getPersistentData().getString(CHEST + "_name") + ".");
            return;
        }
        if (a == Access.OWNER) return;
        BlockState st = e.getLevel().getBlockState(e.getPos());
        boolean social = st.getBlock() instanceof StairBlock || st.getBlock() instanceof DoorBlock || st.getBlock() instanceof ButtonBlock || st.getBlock() instanceof ComputerBlock;
        if (a != Access.NONE && social) return;
        if (e.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem && e.getHitVec() != null
            && access(e.getEntity(), e.getLevel(), e.getPos().relative(e.getHitVec().getDirection())) == Access.OWNER) {   // a block against the street, onto your own lot: it goes in, the street is not used
            e.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
            return;
        }
        e.setCanceled(true);
        resync(e.getEntity(), e.getPos().relative(e.getHitVec() == null ? net.minecraft.core.Direction.UP : e.getHitVec().getDirection()));
    }

    /** A piston on a lot moves only what is on that lot, above the ground: it never pushes into or pulls out the street or a neighbour. */
    @SubscribeEvent
    public static void piston(net.neoforged.neoforge.event.level.PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != WORLD) return;
        Long home = lotAt(e.getPos());
        var h = e.getStructureHelper();
        if (home == null || h == null || !h.resolve()) { if (home == null) e.setCanceled(true); return; }
        java.util.List<BlockPos> all = new java.util.ArrayList<>(h.getToDestroy());
        for (BlockPos bp : h.getToPush()) { all.add(bp); all.add(bp.relative(h.getPushDirection())); }
        all.add(e.getFaceOffsetPos());
        for (BlockPos bp : all) if (!home.equals(lotAt(bp)) || bp.getY() <= GROUND) { e.setCanceled(true); return; }
    }

    /** A refused use or placement: the player's game had already put the block and taken it from the hand; both come back. */
    static void resync(Player pl, BlockPos at) {
        if (!(pl instanceof ServerPlayer sp)) return;
        sp.server.tell(new net.minecraft.server.TickTask(sp.server.getTickCount() + 1, () -> {
            sp.inventoryMenu.sendAllDataToRemote();
            sp.containerMenu.sendAllDataToRemote();
            sp.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(sp.level(), at));
        }));
    }

    /** A bucket (lava, water, anything) is poured where you look, not on a block you touch: in the city and the rooms only on what is yours. */
    @SubscribeEvent
    public static void onPour(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem) || !(e.getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        if (p.level().dimension() != WORLD && p.level().dimension() != Lobby.WORLD) return;
        var hit = p.pick(p.blockInteractionRange(), 1f, true);
        BlockPos at = hit instanceof net.minecraft.world.phys.BlockHitResult bh ? bh.getBlockPos().relative(bh.getDirection()) : p.blockPosition();
        if (access(p, p.level(), at) != Access.OWNER) { e.setCanceled(true); no(p, "Acá no podés volcar nada."); }
    }

    /** No boats in the city or the lobby: they carried people into others' lots. Not put down, and none left there. */
    @SubscribeEvent
    public static void noBoat(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getItemStack().getItem() instanceof net.minecraft.world.item.BoatItem) || e.getLevel().isClientSide()) return;
        if (e.getLevel().dimension() != WORLD && e.getLevel().dimension() != Lobby.WORLD) return;
        e.setCanceled(true);
        if (e.getEntity() instanceof ServerPlayer p) no(p, "En la ciudad no se usan barcos.");
    }
    @SubscribeEvent
    public static void noBoatHere(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (!(e.getEntity() instanceof net.minecraft.world.entity.vehicle.Boat) || e.getLevel().isClientSide()) return;
        if (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD) e.setCanceled(true);
    }

    /** Where each player last stood outside any lot closed to them: walking into one puts them back there, like a wall. */
    static final Map<UUID, double[]> SAFE = new HashMap<>();
    static final Map<UUID, Long> SAID = new HashMap<>();

    /** Someone else's lot that does not let you in, under your feet: back to where you were (a wall), or out to the street when that is far (the owner closed it with you inside). */
    static void out(ServerPlayer p, boolean wall) {
        if (p.level().dimension() != WORLD || staff(p) || p.getY() < GROUND - 1) { SAFE.remove(p.getUUID()); return; }   // only someone else's lot is private; streets and free lots are open to everyone
        Plots d = get(p.server);
        Long k = lotAt(p.blockPosition());
        UUID h = k == null ? null : d.lots.get(k);
        if (h == null || owns(p.server, p.getUUID(), h) || d.lets(p.server, h, p.getUUID())) { SAFE.put(p.getUUID(), new double[]{p.getX(), p.getY(), p.getZ()}); return; }
        if (p.isPassenger()) p.stopRiding();   // (riding something carried you in, and kept you there)
        double[] b = SAFE.get(p.getUUID());
        long now = System.currentTimeMillis();
        if (wall && b != null && p.distanceToSqr(b[0], b[1], b[2]) < 25) {
            p.connection.teleport(b[0], b[1], b[2], 0, 0, java.util.EnumSet.of(net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));   // (the camera stays where you look)
            p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        } else {
            int x = OX + (Math.floorDiv(p.getBlockX() - OX, CELL) + 1) * CELL - ROAD / 2;   // nearest street to the east
            p.teleportTo(x + 0.5, GROUND + 1, p.getZ());
            SAFE.remove(p.getUUID());
        }
        if (now - SAID.getOrDefault(p.getUUID(), 0L) > 3000) { SAID.put(p.getUUID(), now); no(p, "Esa casa es privada: " + (d.open(h) == 0 ? "no entra nadie." : "solo amigos e invitados.")); }
    }

    /** Private plots: an invisible wall round the ones closed to you; HUD info refreshes every second. */
    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        out(p, true);
        if (p.tickCount % 20 != 0) return;
        sync(p);
        if (p.level().dimension() == WORLD) lotMap(p);
    }

    /**
     * Lots around the player for the ground outlines: i,j,kind,house,area,mx,mz,clan;
     * kind 0 yours (or your clan's), 1 for sale to you, 2 someone else's, 3 a neighbour you can take over, 4 free but
     * not touching your lots. The last number is the lot's size, 1-3 (0 when nobody owns it).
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
            if (city(k)) continue;
            UUID o = d.lots.get(k);
            int kind = o == null ? 1 : owns(s, me, o) ? 0 : home && d.touchesWhole(me, k) && !d.clanOwners.containsKey(o) ? 3 : 2;
            if (kind == 4 && (Math.abs(i - bi) > 1 || Math.abs(j - bj) > 1)) continue;   // free but not touching yours: only the ones right by you, for the floating sign
            int[] q = o == null ? new int[]{4, 4, 8} : d.square(o, k);
            b.append(i).append(',').append(j).append(',').append(kind).append(',').append(0).append(',').append(q[2]).append(',').append(q[0]).append(',').append(q[1])
                .append(',').append(o != null && d.clanOwners.containsKey(o) ? 1 : 0).append(',').append(o == null ? 0 : d.lvl(k)).append(';');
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
            int spent = 10 + Math.max(0, o.lotsOf(u) - 1) * 16;   // the prices of that city
            for (int i = 0; i < o.level.getOrDefault(u, 0); i++) spent += 10 << i;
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
                        if (bp.getX() < x0 || bp.getX() >= x0 + LOT || bp.getZ() < z0 || bp.getZ() >= z0 + LOT || !(be instanceof Container c) || c.getContainerSize() == 0) continue;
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
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Phantom) { e.setCanceled(true); return; }   // nobody sleeps here: no phantoms anywhere
        if (e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy && (e.getLevel().dimension() == WORLD || e.getLevel().dimension() == Lobby.WORLD)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Plots d = get(p.server);
        if (d.moved.remove(p.getUUID()) | d.moved.remove(clanOf(p.server, p.getUUID()))) { d.setDirty(); movedToast(p); }
        Integer n = d.refund.remove(p.getUUID());
        if (n == null || n <= 0) return;
        d.setDirty();
        int before = Loot.safeDiamonds(p);
        Ledger.record(p, "reembolso-ciudad", n, before, before + n, "ok", "la ciudad empezó de cero");
        for (int left = n; left > 0; left -= 64) {
            ItemStack st = new ItemStack(Items.DIAMOND, Math.min(64, left));
            Loot.mark(st, Loot.SAFE, Loot.RISK);
            if (!p.getInventory().add(st)) p.drop(st, false);
        }
        Fx.toast(p, Fx.CYAN, "LA CIUDAD EMPEZÓ DE CERO", "+" + n + " DIAMANTES GUARDADOS|Lo que pagaste por tu parcela y lo que tenías en cofres. Elegí tu lugar nuevo en el mapa [M].");
    }
}
