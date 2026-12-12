package com.rodsquare.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Your room: where you start every time. A dark room of your own (nobody else is ever in it) with the computer:
 * the computer takes you to the city, shows how you're doing and has the shop. Things you buy end up here;
 * for now that's pictures for the walls, with any image or GIF from your PC.
 */
public final class Rooms extends SavedData {
    /** Rooms float in the lobby dimension, one every 96 blocks along x, far from everything else there. */
    static final int Y = 100, Z = 2000, SPACING = 96, VERSION = 3, FRAME_PRICE = 5;
    /** Picture slots (room-local): {wall: 0 west, 1 east, 2 south; start along the wall; bottom y; width; height}. */
    static final int[][] FRAMES = {{0, 3, 2, 3, 2}, {0, 7, 2, 3, 2}, {1, 3, 2, 3, 2}, {1, 7, 2, 3, 2}, {2, 2, 2, 3, 2}, {2, 6, 2, 3, 2}};
    /** Where you stand when you arrive (room-local), looking at the computer. */
    static final double IN_X = 5.5, IN_Z = 5.5;
    static final int PC_X = 5, PC_Y = 2, PC_Z = 1;

    final Map<UUID, Integer> slots = new HashMap<>(), built = new HashMap<>();
    final Map<UUID, List<String>> frames = new HashMap<>();   // one entry per picture bought: its media key, "" until chosen
    int next;
    /** Bought in the shop: the notebook (the PC anywhere, with N) and a parcel paid for but not placed yet. */
    final java.util.Set<UUID> notebook = new java.util.HashSet<>(), parcel = new java.util.HashSet<>();
    static final int NOTEBOOK_PRICE = 2;

    static int ox(int slot) { return slot * SPACING; }

    static Rooms get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Rooms::new, Rooms::load, null), "network_rooms");
    }

    static Rooms load(CompoundTag t, HolderLookup.Provider p) {
        Rooms d = new Rooms();
        CompoundTag sl = t.getCompound("slots"), bt = t.getCompound("built"), fr = t.getCompound("frames");
        for (String k : sl.getAllKeys()) d.slots.put(UUID.fromString(k), sl.getInt(k));
        for (String k : bt.getAllKeys()) d.built.put(UUID.fromString(k), bt.getInt(k));
        for (String k : fr.getAllKeys()) { List<String> l = new ArrayList<>(); for (Tag e : fr.getList(k, Tag.TAG_STRING)) l.add(e.getAsString()); d.frames.put(UUID.fromString(k), l); }
        d.next = t.getInt("next");
        for (Tag e : t.getList("notebook", Tag.TAG_STRING)) d.notebook.add(UUID.fromString(e.getAsString()));
        for (Tag e : t.getList("parcel", Tag.TAG_STRING)) d.parcel.add(UUID.fromString(e.getAsString()));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        CompoundTag sl = new CompoundTag(), bt = new CompoundTag(), fr = new CompoundTag();
        slots.forEach((k, v) -> sl.putInt(k.toString(), v));
        built.forEach((k, v) -> bt.putInt(k.toString(), v));
        frames.forEach((k, v) -> { ListTag l = new ListTag(); v.forEach(s -> l.add(StringTag.valueOf(s))); fr.put(k.toString(), l); });
        ListTag nb = new ListTag(), pa = new ListTag();
        notebook.forEach(u -> nb.add(StringTag.valueOf(u.toString())));
        parcel.forEach(u -> pa.add(StringTag.valueOf(u.toString())));
        t.put("notebook", nb); t.put("parcel", pa);
        t.put("slots", sl); t.put("built", bt); t.put("frames", fr); t.putInt("next", next);
        return t;
    }

    List<String> framesOf(UUID u) { return frames.computeIfAbsent(u, k -> new ArrayList<>()); }

    // ------------------------------------------------------------------ building

    static BlockState b(String id) {
        try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), id, false).blockState(); }
        catch (Exception e) { NetworkMod.LOG.error("bad room block {}", id); return Blocks.AIR.defaultBlockState(); }
    }

    /** The room is a void: a black floor that fades into nothing, the computer on a block under one light, a door
     *  standing alone behind you. Invisible walls keep you near; your pictures float where the walls would be. */
    static void build(ServerLevel l, int ox) {
        BlockState air = Blocks.AIR.defaultBlockState(), black = b("minecraft:black_concrete"), fence = Blocks.BARRIER.defaultBlockState(), pool = b("minecraft:polished_blackstone");   // the floor near the computer catches the light
        for (int x = -12; x <= 22; x++) for (int y = -1; y <= 12; y++) for (int z = -12; z <= 24; z++) {
            boolean shell = x == -12 || x == 22 || z == -12 || z == 24 || y == 12, in = x >= 0 && x <= 10 && z >= 0 && z <= 12;
            boolean wall = in && y >= 1 && (y == 7 || y < 7 && (x == 0 || x == 10 || z == 0 || z == 12));
            l.setBlock(new BlockPos(ox + x, Y + y, Z + z), y == 0 && in ? pool : y == 0 || shell && y > 0 ? black : wall ? fence : air, 2);
        }
        String[][] things = {
            {"5", "1", "1", "minecraft:polished_blackstone"},
            {"5", "4", "2", "minecraft:light[level=13]"}, {"5", "3", "10", "minecraft:light[level=5]"}};
        for (int x = 3; x <= 7; x++) for (int z = 0; z <= 4; z++) {   // the lift cage around the computer: four posts and a frame on top
            boolean cx = x == 3 || x == 7, cz = z == 0 || z == 4;
            if (cx && cz) for (int y = 1; y <= 4; y++) l.setBlock(new BlockPos(ox + x, Y + y, Z + z), b("minecraft:iron_bars"), 2);
            if (cx || cz) l.setBlock(new BlockPos(ox + x, Y + 5, Z + z), b("minecraft:polished_blackstone"), 2);
        }
        for (String[] t : things) l.setBlock(new BlockPos(ox + Integer.parseInt(t[0]), Y + Integer.parseInt(t[1]), Z + Integer.parseInt(t[2])), b(t[3]), 2);
        l.setBlock(new BlockPos(ox + PC_X, Y + PC_Y, Z + PC_Z), NetworkMod.COMPUTER.get().defaultBlockState()
            .setValue(ComputerBlock.FACING, net.minecraft.core.Direction.SOUTH).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true), 2);
    }

    // ------------------------------------------------------------------ moving

    /** Home: your room (built the first time, rebuilt when the room design changes). */
    static void send(ServerPlayer p) {
        MinecraftServer s = p.server;
        ServerLevel l = s.getLevel(Lobby.WORLD);
        if (l == null) return;
        Rooms d = get(s);
        Integer slot = d.slots.get(p.getUUID());
        if (slot == null) { slot = d.next++; d.slots.put(p.getUUID(), slot); d.setDirty(); }
        if (d.built.getOrDefault(p.getUUID(), 0) < VERSION) { build(l, ox(slot)); d.built.put(p.getUUID(), VERSION); d.setDirty(); }
        if (p.level() != l) Fx.travel(p);
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(l, ox(slot) + IN_X, Y + 1, Z + IN_Z, 180, 0);
        p.fallDistance = 0;
        state(p);
    }

    static boolean inRoom(ServerPlayer p) { return p.level().dimension() == Lobby.WORLD && Math.abs(p.getZ() - (Z + 6)) < 40 && p.getY() > Y - 30; }

    /** ENTRAR from the computer: the screen pulls you in (like the terminals of EL POZO), then you ride the lift up into the city. */
    static final Map<UUID, Integer> LIFT = new HashMap<>();
    static void toCity(ServerPlayer p) {
        if (p.level().dimension() != Lobby.WORLD || LIFT.containsKey(p.getUUID())) return;
        int slot = get(p.server).slots.getOrDefault(p.getUUID(), 0);
        LIFT.put(p.getUUID(), 38);
        Net.send(p, "suck", Map.of("x", ox(slot) + PC_X + 0.5, "y", Y + PC_Y + 0.5, "z", Z + PC_Z + 0.5));
    }
    static void tick(MinecraftServer s) {
        LIFT.entrySet().removeIf(en -> {
            ServerPlayer p = s.getPlayerList().getPlayer(en.getKey());
            if (p == null || p.level().dimension() != Lobby.WORLD) return true;
            en.setValue(en.getValue() - 1);
            if (en.getValue() > 0) return false;
            Plots.arrive(p, false);
            return true;
        });
    }

    // ------------------------------------------------------------------ the computer and the shop

    /** Pictures and where the room is, for drawing the pictures on the walls. */
    static void state(ServerPlayer p) {
        Rooms d = get(p.server);
        int slot = d.slots.getOrDefault(p.getUUID(), 0);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", ox(slot)); m.put("y", Y); m.put("z", Z);
        m.put("frames", d.framesOf(p.getUUID())); m.put("price", FRAME_PRICE); m.put("max", FRAMES.length);
        Net.send(p, "roomState", m);
    }

    /** The room's computer: everything the screen shows, then it opens on the client. */
    /** The notebook is everybody's now: your PC opens anywhere, free. */
    static boolean hasNotebook(ServerPlayer p) { return true; }
    /** A parcel paid in the shop is used up when you place it on the map. */
    static boolean takeParcel(ServerPlayer p) { Rooms d = get(p.server); boolean had = d.parcel.remove(p.getUUID()); if (had) d.setDirty(); return had; }

    static void pc(ServerPlayer p) { pc(p, false); }
    /** quiet: another tab of the notebook, not opening it (no sound). */
    static void pc(ServerPlayer p, boolean quiet) {
        Plots.sync(p);
        state(p);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("notebook", get(p.server).notebook.contains(p.getUUID())); m.put("parcel", get(p.server).parcel.contains(p.getUUID()));
        m.put("stored", Plots.stored(p)); m.put("inRoom", inRoom(p)); m.put("entry", Lobby.ENTRY.contains(p.getUUID()));
        m.put("safe", Loot.safeDiamonds(p)); m.put("have", p.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND));
        m.put("online", p.server.getPlayerCount()); m.put("city", p.server.getLevel(Plots.WORLD) == null ? 0 : p.server.getLevel(Plots.WORLD).players().size());
        m.put("chest", Plots.chest(p)); m.put("house", Plots.houseModel(p));
        Net.send(p, "roomPc", m);
        if (!quiet) Fx.sound(p, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 0.5f, 1.8f);
    }

    static void buy(ServerPlayer p, String item) {
        int have = p.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND);
        if ("notebook".equals(item) || "parcela".equals(item)) {
            Rooms d = get(p.server);
            boolean nb = item.equals("notebook");
            int price = nb ? NOTEBOOK_PRICE : Plots.HOME_PRICE;
            if (nb ? d.notebook.contains(p.getUUID()) : d.parcel.contains(p.getUUID()) || Plots.hasHome(p)) { Fx.err(p, "TIENDA", "Eso ya lo tenés."); return; }
            if (!Plots.pay(p, price)) { Fx.err(p, "TIENDA", (nb ? "La notebook" : "La parcela") + " cuesta " + price + " diamantes. Tenés " + have + ": te faltan " + (price - have) + ". Salen de EL EXTERIOR."); return; }
            (nb ? d.notebook : d.parcel).add(p.getUUID());
            d.setDirty();
            Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.8f, nb ? 1.5f : 1.1f);
            Fx.toast(p, nb ? Fx.RED : Fx.YELLOW, nb ? "MEJORA PERMANENTE" : "PARCELA COMPRADA", nb ? "NOTEBOOK|Apretá N en cualquier lado: es tu PC." : "TU CASA SE DESBLOQUEÓ|Elegí dónde va: doble click en un lote libre del mapa.");
            pc(p);
            return;
        }
        if (!"foto".equals(item)) return;
        if (p.getInventory().getFreeSlot() < 0) { Fx.err(p, "TIENDA", "Tenés el inventario lleno: hacé lugar y volvé a comprar (no se te cobró nada)."); return; }
        var painting = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersive_paintings", "painting"));
        if (painting != net.minecraft.world.item.Items.AIR) {   // a real painting you hang wherever you build, with your own image
            if (!Loot.paySafe(p, FRAME_PRICE)) { Fx.err(p, "TIENDA", "Un cuadro cuesta " + FRAME_PRICE + " diamantes guardados. Tenés " + Loot.safeDiamonds(p) + ": te faltan " + (FRAME_PRICE - Loot.safeDiamonds(p)) + "."); return; }
            net.minecraft.world.item.ItemStack st = new net.minecraft.world.item.ItemStack(painting);
            Loot.mark(st, Loot.SAFE, Loot.RISK);
            if (!p.getInventory().add(st)) p.drop(st, false);
            Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
            Fx.toast(p, Fx.CYAN, "TIENDA", "CUADRO COMPRADO|Está en tu inventario: colgalo en tu casa y elegí tu imagen.");
            pc(p);
            return;
        }
        Rooms d = get(p.server);
        List<String> f = d.framesOf(p.getUUID());
        if (f.size() >= FRAMES.length) { Fx.err(p, "TIENDA", "Ya llenaste las paredes: cambiá la imagen de un cuadro."); return; }
        if (!Loot.paySafe(p, FRAME_PRICE)) { Fx.err(p, "TIENDA", "Un cuadro cuesta " + FRAME_PRICE + " diamantes guardados. Tenés " + Loot.safeDiamonds(p) + ": te faltan " + (FRAME_PRICE - Loot.safeDiamonds(p)) + "."); return; }
        f.add("");
        d.setDirty();
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f);
        Fx.toast(p, Fx.CYAN, "TIENDA", "CUADRO COMPRADO|Elegí una imagen o un GIF de tu PC para colgarlo.");
        state(p);
        Net.send(p, "framePick", Map.of("i", f.size() - 1));
    }

    static void setFrame(ServerPlayer p, int i, String key) {
        Rooms d = get(p.server);
        List<String> f = d.framesOf(p.getUUID());
        if (i < 0 || i >= f.size() || !Media.exists(p.server, key)) return;
        f.set(i, key);
        d.setDirty();
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PAINTING_PLACE, 1f, 1f);
        state(p);
    }

    static boolean canUpload(ServerPlayer p) { return !get(p.server).framesOf(p.getUUID()).isEmpty(); }
}
