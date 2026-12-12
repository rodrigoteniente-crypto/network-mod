package com.rodsquare.network;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * MERCADO: players sell what they personalised (things with stickers) for the diamonds they ask, worn or not.
 * Put up for sale, the thing leaves the seller's inventory and the server keeps it until someone buys it or the seller
 * takes it back: nobody can sell it twice. No cut. 1 to 5000 diamonds, ten at a time each. A seller who is away when
 * it sells gets the diamonds when they come back.
 */
public final class Market extends SavedData {
    static final int MAX_EACH = 10, MAX_PRICE = 5000;

    record Listing(int id, UUID seller, String name, ItemStack item, int price, long at) { }

    final Map<Integer, Listing> list = new LinkedHashMap<>();
    final Map<UUID, Integer> owed = new HashMap<>();
    int nextId = 1;

    static Market get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Market::new, Market::load, null), "network_market");
    }

    static Market load(CompoundTag t, HolderLookup.Provider pr) {
        Market m = new Market();
        m.nextId = Math.max(1, t.getInt("next"));
        for (var e : t.getList("l", 10)) {
            CompoundTag c = (CompoundTag) e;
            ItemStack st = ItemStack.parseOptional(pr, c.getCompound("item"));
            if (st.isEmpty()) continue;
            m.list.put(c.getInt("id"), new Listing(c.getInt("id"), c.getUUID("u"), c.getString("n"), st, c.getInt("p"), c.getLong("at")));
        }
        CompoundTag ow = t.getCompound("owed");
        for (String k : ow.getAllKeys()) m.owed.put(UUID.fromString(k), ow.getInt(k));
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider pr) {
        t.putInt("next", nextId);
        ListTag l = new ListTag();
        for (Listing x : list.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", x.id()); c.putUUID("u", x.seller()); c.putString("n", x.name()); c.put("item", x.item().save(pr)); c.putInt("p", x.price()); c.putLong("at", x.at());
            l.add(c);
        }
        t.put("l", l);
        CompoundTag ow = new CompoundTag();
        owed.forEach((k, v) -> ow.putInt(k.toString(), v));
        t.put("owed", ow);
        return t;
    }

    /** Only personalised things: with stickers on them. */
    static boolean sellable(ItemStack st) {   // (a backpack, shell or keyboard thing, or a shirt with its patches, too)
        var t = Stickers.data(st);
        return !st.isEmpty() && !t.contains(Stickers.CAPSULE) && (!t.getList(Stickers.TAG, 10).isEmpty() || t.contains(Stickers.UNLOCK) || t.contains(Stickers.BAGSKIN) || !t.getList(Stickers.TEEDATA, 10).isEmpty());
    }

    /** The player's design that thing is a loose copy of (approved and not taken back), or null. */
    static Stickers.Def made(net.minecraft.server.MinecraftServer s, ItemStack st) {
        var t = Stickers.data(st);
        if (st.isEmpty() || !t.contains(Stickers.STICKER)) return null;
        Stickers d = Stickers.get(s);
        Stickers.Def f = d.defs.get(t.getCompound(Stickers.STICKER).getInt("i"));
        return f != null && f.made() && f.state() == 0 && !d.revoked.contains(f.buy()) ? f : null;
    }

    static void send(ServerPlayer p) {
        Market m = get(p.server);
        List<Object> out = new ArrayList<>();
        for (Listing x : m.list.values()) out.add(Map.of("id", x.id(), "u", x.seller().toString(), "who", x.name(), "mine", x.seller().equals(p.getUUID()), "p", x.price(), "item", x.item().save(p.registryAccess()).toString()));
        Net.send(p, "mk", Map.of("l", out, "max", MAX_EACH));
    }

    static void msg(ServerPlayer p, String kind, JsonObject o) {
        Market m = get(p.server);
        switch (kind) {
            case "mkGet" -> send(p);
            case "mkSell" -> {
                int slot = Net.i(o, "slot", -1), price = Net.i(o, "p", 0);
                if (slot < 0 || slot >= 36) return;
                if (price < 1 || price > MAX_PRICE) { Stickers.say(p, false, "El precio va de 1 a " + MAX_PRICE + " diamantes."); return; }
                if (m.list.values().stream().filter(x -> x.seller().equals(p.getUUID())).count() >= MAX_EACH) { Stickers.say(p, false, "Tenés " + MAX_EACH + " cosas en venta: retirá una antes."); return; }
                ItemStack st = p.getInventory().getItem(slot);
                Stickers.Def made = made(p.server, st);   // a copy of a design from the workshop: its maker sells it loose, one at a time
                if (made != null && !made.makerId().equals(p.getStringUUID())) { Stickers.say(p, false, "Eso lo hizo " + made.maker() + ": solo vendés lo tuyo."); return; }
                if (made == null && !sellable(st)) { Stickers.say(p, false, "En el mercado solo van cosas personalizadas (con stickers) o copias de tus diseños."); return; }
                String maker = Stickers.data(st).getString("network_owner");
                if (!maker.isEmpty() && !maker.equals(p.getGameProfile().getName())) { Stickers.say(p, false, "Eso lo hizo " + maker + ": solo vendés lo tuyo."); return; }
                ItemStack taken = made != null ? st.split(1) : st.copy();
                if (made == null) p.getInventory().setItem(slot, ItemStack.EMPTY);
                int id = m.nextId++;
                m.list.put(id, new Listing(id, p.getUUID(), p.getGameProfile().getName(), taken, price, System.currentTimeMillis()));
                m.setDirty();
                Persist.soon(p);
                NetworkMod.LOG.info("[mercado] {} publicó #{} {} a {}", p.getGameProfile().getName(), id, taken.getHoverName().getString(), price);
                Stickers.say(p, true, "En venta a " + price + " diamantes. Lo podés retirar cuando quieras.");
                send(p);
            }
            case "mkTake" -> {
                Listing x = m.list.get(Net.i(o, "id", -1));
                if (x == null || !x.seller().equals(p.getUUID())) return;
                if (p.getInventory().getFreeSlot() < 0) { Stickers.say(p, false, "Hacé lugar en tu inventario."); return; }
                m.list.remove(x.id());
                m.setDirty();
                Stickers.hand(p, x.item().copy());
                Persist.soon(p);
                Stickers.say(p, true, "Retirado: volvió a tu inventario.");
                send(p);
            }
            case "mkBuy" -> {
                Listing x = m.list.get(Net.i(o, "id", -1));
                if (x == null) { Stickers.say(p, false, "Ya no está en venta."); send(p); return; }
                if (x.seller().equals(p.getUUID())) return;
                if (p.getInventory().getFreeSlot() < 0) { Stickers.say(p, false, "Tenés el inventario lleno: hacé lugar (no se te cobró nada)."); return; }
                int have = p.getInventory().countItem(Items.DIAMOND) + Loot.chestDiamonds(p, true);
                if (have < x.price()) { Stickers.say(p, false, "Cuesta " + x.price() + " diamantes y tenés " + have + " (encima y en los cofres de tu parcela)."); return; }
                int took = p.getInventory().clearOrCountMatchingItems(st -> st.is(Items.DIAMOND), Math.min(x.price(), p.getInventory().countItem(Items.DIAMOND)), p.inventoryMenu.getCraftSlots());
                if (x.price() > took) took += Loot.takeChests(p, x.price() - took);
                if (took != x.price()) Audit.alert(p, 3, "cobro-incompleto", "mercado #" + x.id() + ": se cobraron " + took + " de " + x.price());
                m.list.remove(x.id());
                m.setDirty();
                Loot.spent(p, took);
                Loot.tell(p);
                Ledger.record(p, "mercado-compra", -took, have, have - took, took == x.price() ? "ok" : "incompleto", "#" + x.id() + " de " + x.name() + ": " + x.item().getHoverName().getString());
                Stickers.hand(p, x.item().copy());
                ServerPlayer seller = p.server.getPlayerList().getPlayer(x.seller());
                if (seller != null) pay(seller, took, x);
                else { m.owed.merge(x.seller(), took, Integer::sum); m.setDirty(); }
                Persist.soon(p);
                Fx.sound(p, net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.6f, 1.6f);
                Stickers.say(p, true, "Compraste " + x.item().getHoverName().getString() + " a " + x.name() + ".");
                send(p);
            }
            default -> { }
        }
    }

    static void pay(ServerPlayer seller, int n, Listing x) {
        int before = Loot.safeDiamonds(seller);
        Ledger.record(seller, "mercado-venta", n, before, before + n, "ok", x == null ? "ventas mientras no estabas" : "#" + x.id() + ": " + x.item().getHoverName().getString());
        for (int left = n; left > 0; left -= 64) Stickers.hand(seller, new ItemStack(Items.DIAMOND, Math.min(64, left)));
        Persist.soon(seller);
        Fx.toast(seller, Fx.CYAN, "MERCADO", "VENDISTE|" + (x == null ? "Mientras no estabas: " : x.item().getHoverName().getString() + ": ") + n + " diamantes.");
    }

    /** Back: what sold while you were away. */
    static void login(ServerPlayer p) {
        Market m = get(p.server);
        Integer n = m.owed.remove(p.getUUID());
        if (n != null && n > 0) { m.setDirty(); pay(p, n, null); }
    }
}
