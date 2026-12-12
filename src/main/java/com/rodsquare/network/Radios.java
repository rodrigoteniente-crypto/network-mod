package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Portable radios, the server's side: a thing like any other (it can be lost), bought in the TIENDA, personalised in
 * CUBOS. In a hand or on the floor, on, it plays a station for everyone near: the server only says where each one is and
 * what it plays (every player's game plays it, from there, in time with the station's clock).
 */
@EventBusSubscriber(modid = "network")
public final class Radios {
    static final String TAG = "network_radio";
    static final int PRICE = 20;
    /** Off since 0.68.1: players dropped (timed out) right after one was turned on in a crowd (its songs went whole to everyone at once: see Radio.QUEUE).
     *  The owner turns them on again from the notebook's RADIO page ("radios" = "on" in the server's settings), and off the same way. */
    static boolean off(net.minecraft.server.MinecraftServer s) { return !"on".equals(Social.get(s).cfg.get("radios")); }
    static boolean offClient() { return !"on".equals(NetClient.cfg.get("radios")); }
    static final double HEAR = 28;
    static final Set<RadioBlockEntity> PLACED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    static boolean is(ItemStack st) { return st.is(NetworkMod.RADIO_ITEM.get()); }
    static CompoundTag of(ItemStack st) { return st.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(TAG); }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        switch (kind) {
            case "rdBuy" -> { if (!Social.shopOff(p, "radio")) buy(p); }
            case "rdSet" -> set(p, o);
            default -> { }
        }
    }

    static void buy(ServerPlayer p) {
        if (off(p.server)) { Stickers.say(p, false, "La radio portátil está apagada por un arreglo."); return; }
        int have = Loot.safeDiamonds(p);
        if (p.getInventory().getFreeSlot() < 0) { Stickers.say(p, false, "Tenés el inventario lleno: hacé un lugar."); return; }
        if (!Loot.paySafe(p, PRICE)) { Stickers.say(p, false, "La radio cuesta " + PRICE + " diamantes y tenés " + have + " guardados (encima y en los cofres de tu casa)."); return; }
        p.getInventory().add(new ItemStack(NetworkMod.RADIO_ITEM.get()));
        Stickers.say(p, true, "¡Tu radio! Tenela en la mano y tocá el click derecho para elegir la estación. También la podés dejar en el piso.");
        Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.4f);
        NetworkMod.LOG.info("[radio] {} compró una radio", p.getGameProfile().getName());
    }

    /** Its menu: the one in your hand, or one on the floor near you. */
    static void open(ServerPlayer p, BlockPos pos) {
        if (off(p.server)) { Stickers.say(p, false, "La radio portátil está apagada por un arreglo."); return; }
        if (pos != null) {
            if (!(p.level().getBlockEntity(pos) instanceof RadioBlockEntity be)) return;
            Net.send(p, "rdOpen", Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "s", be.station, "on", be.on, "b", true, "v", be.vol));
        } else {
            CompoundTag r = of(p.getMainHandItem());
            Net.send(p, "rdOpen", Map.of("s", r.getString("s"), "on", r.getBoolean("on"), "b", false, "v", r.contains("v") ? r.getInt("v") : 100));
        }
    }

    /** Station and on/off: of the radio in your hand, or of one on the floor (yours to touch: on a lot, its owner's; TAKE: back to your inventory). */
    static void set(ServerPlayer p, JsonObject o) {
        String s = Net.s(o, "s", "");
        boolean on = o.has("on") && o.get("on").getAsBoolean();
        int vol = Math.max(0, Math.min(100, Net.i(o, "v", 100)));
        if (s.length() > 64) return;
        if (Net.b(o, "b")) {
            BlockPos pos = new BlockPos(Net.i(o, "x", 0), Net.i(o, "y", 0), Net.i(o, "z", 0));
            if (p.distanceToSqr(Vec3.atCenterOf(pos)) > 8 * 8 || !(p.level().getBlockEntity(pos) instanceof RadioBlockEntity be)) return;
            if (p.level().dimension() == Plots.WORLD && Plots.access(p, p.level(), pos) == Plots.Access.NONE) { Stickers.say(p, false, "Esa radio no es tuya."); return; }
            if (Net.b(o, "take")) {   // back to your inventory, with its station (and its stickers: the block's own come back with it)
                p.level().destroyBlock(pos, true, p);
                return;
            }
            be.station = s; be.on = on; be.vol = vol; be.setChanged();
            p.level().sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
        } else {
            ItemStack st = p.getMainHandItem();
            if (!is(st)) return;
            CustomData.update(DataComponents.CUSTOM_DATA, st, t -> { CompoundTag c = new CompoundTag(); c.putString("s", s); c.putBoolean("on", on); c.putInt("v", vol); t.put(TAG, c); });
        }
    }

    /** Every half second: where the radios on are (in hands and on floors), to each player near them. */
    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 10 != 5 || off(e.getServer())) return;
        List<Object[]> all = new ArrayList<>();   // {level, x, y, z, station}
        for (ServerLevel l : e.getServer().getAllLevels()) for (ServerPlayer p : l.players())
            for (ItemStack st : new ItemStack[]{p.getMainHandItem(), p.getOffhandItem()}) {
                if (!is(st)) continue;
                CompoundTag r = of(st);
                if (r.getBoolean("on") && !r.getString("s").isEmpty()) { all.add(new Object[]{l, p.getX(), p.getEyeY() - 0.5, p.getZ(), r.getString("s"), r.contains("v") ? r.getInt("v") : 100}); break; }
            }
        for (RadioBlockEntity be : new ArrayList<>(PLACED))
            if (be.on && !be.station.isEmpty() && !be.isRemoved() && be.getLevel() instanceof ServerLevel l)
                all.add(new Object[]{l, be.getBlockPos().getX() + 0.5, be.getBlockPos().getY() + 0.5, be.getBlockPos().getZ() + 0.5, be.station, be.vol});
        for (ServerLevel l : e.getServer().getAllLevels()) for (ServerPlayer p : l.players()) {
            List<Object> near = new ArrayList<>();
            for (Object[] a : all) if (a[0] == l && p.distanceToSqr((Double) a[1], (Double) a[2], (Double) a[3]) < (HEAR + 8) * (HEAR + 8)) near.add(List.of(a[1], a[2], a[3], a[4], a[5]));
            if (!near.isEmpty() || p.getPersistentData().getBoolean("network_rdheard")) {
                Net.send(p, "rdSrc", Map.of("l", near));
                p.getPersistentData().putBoolean("network_rdheard", !near.isEmpty());
            }
        }
    }
}
