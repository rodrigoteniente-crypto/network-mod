package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * What chests wear: a colour (free) and a skin (bought once in the TIENDA, then on any chest of yours). Kept by the
 * chest's place; a double chest's on its right half, as its stickers. Everyone in a world is told what its chests wear.
 */
@EventBusSubscriber(modid = "network")
public final class ChestLooks extends SavedData {
    static final String[] SKIN = {"SIN SKIN", "CARBONO", "METAL", "NEÓN", "RODSQUARE", "MÁRMOL", "CAMUFLAJE"};
    /** Their textures (entity/chest/<file>, _left, _right); 0 is the plain light wood a colour goes on. */
    static final String[] FILE = {"pintado", "carbono", "metal", "neon", "rodsquare", "marmol", "camuflaje"};
    static final int PRICE = 15;
    static final int[] COLORS = {0xFF0000, 0x2F7BFF, 0x53FC18, 0x9B4DFF, 0xFFD23F, 0x00E5FF, 0xF2F4F4, 0xFF8A1F, 0x1C1C1C, 0x3A3D42, 0xC8B48A, 0x4B5A2E};
    static final String[] COLOR_NAME = {"ROJO", "AZUL", "VERDE", "VIOLETA", "AMARILLO", "CIAN", "BLANCO", "NARANJA", "NEGRO", "GRAFITO", "ARENA", "MILITAR"};

    /** World -> place -> {skin, colour (0 none, else its number + 1)}. */
    final Map<String, Map<Long, int[]>> looks = new HashMap<>();
    /** Who bought which skins: bit s for skin s. */
    final Map<UUID, Integer> owned = new HashMap<>();

    static ChestLooks get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(ChestLooks::new, ChestLooks::load, null), "network_chests");
    }

    static ChestLooks load(CompoundTag t, HolderLookup.Provider p) {
        ChestLooks d = new ChestLooks();
        CompoundTag w = t.getCompound("looks");
        for (String dim : w.getAllKeys()) {
            CompoundTag c = w.getCompound(dim);
            Map<Long, int[]> m = new HashMap<>();
            for (String k : c.getAllKeys()) { int[] v = c.getIntArray(k); if (v.length == 2) m.put(Long.parseLong(k), v); }
            d.looks.put(dim, m);
        }
        CompoundTag o = t.getCompound("owned");
        for (String k : o.getAllKeys()) d.owned.put(UUID.fromString(k), o.getInt(k));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        CompoundTag w = new CompoundTag();
        looks.forEach((dim, m) -> { CompoundTag c = new CompoundTag(); m.forEach((k, v) -> c.putIntArray(Long.toString(k), v)); w.put(dim, c); });
        t.put("looks", w);
        CompoundTag o = new CompoundTag();
        owned.forEach((u, m) -> o.putInt(u.toString(), m));
        t.put("owned", o);
        return t;
    }

    Map<Long, int[]> at(Level l) { return looks.computeIfAbsent(l.dimension().location().toString(), k -> new HashMap<>()); }
    int mine(UUID u) { return owned.getOrDefault(u, 0); }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        switch (kind) {
            case "ckMine" -> mine(p);
            case "ckBuy" -> buy(p, Net.i(o, "s", 0));
            case "ckSet" -> set(p, o);
            default -> { }
        }
    }

    static void mine(ServerPlayer p) { Net.send(p, "ckMine", Map.of("m", get(p.server).mine(p.getUUID()))); }

    static void buy(ServerPlayer p, int s) {
        if (s < 1 || s >= SKIN.length) return;
        ChestLooks d = get(p.server);
        int m = d.mine(p.getUUID()), have = Loot.safeDiamonds(p);
        if ((m & 1 << s) != 0) { Stickers.say(p, false, "La skin " + SKIN[s] + " ya es tuya."); return; }
        if (!Loot.paySafe(p, PRICE)) { Stickers.say(p, false, "La skin cuesta " + PRICE + " diamantes y tenés " + have + " guardados (encima y en los cofres de tu casa)."); return; }
        d.owned.put(p.getUUID(), m | 1 << s);
        d.setDirty();
        Stickers.say(p, true, "¡Skin " + SKIN[s] + "! Ponela en tus cofres: abrí uno y tocá PERSONALIZAR.");
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.4f);
        NetworkMod.LOG.info("[cofres] {} compró la skin {}", p.getGameProfile().getName(), SKIN[s]);
        mine(p);
    }

    /** CUBOS: a chest of yours gets a colour and a skin (one you bought). */
    static void set(ServerPlayer p, JsonObject o) {
        ServerLevel l = Stickers.city(p);
        BlockPos pos = Stickers.canon(l, new BlockPos(Net.i(o, "wx", 0), Net.i(o, "wy", 0), Net.i(o, "wz", 0)));
        if (!Stickers.chest(l.getBlockState(pos))) return;
        if (Plots.access(p, l, pos) != Plots.Access.OWNER) { Stickers.say(p, false, "Ese cofre no es tuyo."); return; }
        ChestLooks d = get(p.server);
        int s = Math.max(0, Math.min(SKIN.length - 1, Net.i(o, "s", 0))), c = Math.max(0, Math.min(COLORS.length, Net.i(o, "c", 0)));
        if (s > 0 && (d.mine(p.getUUID()) & 1 << s) == 0 && !Plots.staff(p)) { Stickers.say(p, false, "Esa skin se compra en la TIENDA."); return; }
        if (s == 0 && c == 0) d.at(l).remove(pos.asLong()); else d.at(l).put(pos.asLong(), new int[]{s, c});
        d.setDirty();
        tell(l, pos, s, c);
    }

    static void tell(ServerLevel l, BlockPos pos, int s, int c) {
        for (ServerPlayer t : l.players()) Net.send(t, "ckLook", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "s", s, "c", c));
    }

    /** Every chest's look in the world you are in. */
    static void sendWorld(ServerPlayer p) {
        List<Object> out = new ArrayList<>();
        get(p.server).at(p.level()).forEach((k, v) -> { BlockPos b = BlockPos.of(k); out.add(List.of(b.getX(), b.getY(), b.getZ(), v[0], v[1])); });
        Net.send(p, "ckAll", Map.of("l", out));
    }

    @SubscribeEvent
    public static void in(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) { sendWorld(p); mine(p); } }
    @SubscribeEvent
    public static void moved(PlayerEvent.PlayerChangedDimensionEvent e) { if (e.getEntity() instanceof ServerPlayer p) sendWorld(p); }

    /** A chest broken: its look goes (a double chest's, from either half). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void broken(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getLevel() instanceof ServerLevel l) || !Stickers.chest(e.getState())) return;
        ChestLooks d = get(l.getServer());
        BlockPos c = Stickers.canon(l, e.getPos());
        boolean had = d.at(l).remove(c.asLong()) != null | d.at(l).remove(e.getPos().asLong()) != null;
        if (had) { d.setDirty(); tell(l, c, 0, 0); }
    }
}
