package com.rodsquare.network;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Deposited diamonds per player + append-only ledger (world/network-ledger.log). */
public final class Economy extends SavedData {
    static final int WITHDRAW_STEP = 16;
    final Map<UUID, Long> balances = new HashMap<>();

    static Economy of(ServerPlayer p) { return get(p.server); }

    static Economy get(net.minecraft.server.MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Economy::new, Economy::load, null), "network_economy");
    }

    static Economy load(CompoundTag t, HolderLookup.Provider pr) {
        Economy e = new Economy();
        for (String k : t.getAllKeys()) e.balances.put(UUID.fromString(k), t.getLong(k));
        return e;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider pr) {
        balances.forEach((k, v) -> t.putLong(k.toString(), v));
        return t;
    }

    static long balance(ServerPlayer p) { return of(p).balances.getOrDefault(p.getUUID(), 0L); }

    /** Applies a signed change; refuses to go below zero. */
    static boolean change(ServerPlayer p, long delta, String reason) {
        Economy e = of(p);
        long nb = e.balances.getOrDefault(p.getUUID(), 0L) + delta;
        if (nb < 0) return false;
        e.balances.put(p.getUUID(), nb);
        e.setDirty();
        try {
            Files.writeString(p.server.getWorldPath(LevelResource.ROOT).resolve("network-ledger.log"),
                Instant.now() + " " + p.getUUID() + " " + p.getGameProfile().getName() + " " + reason + " " + delta + " -> " + nb + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ex) {
            NetworkMod.LOG.error("ledger write failed", ex);
        }
        sync(p);
        return true;
    }

    static void sync(ServerPlayer p) { PacketDistributor.sendToPlayer(p, new NetworkMod.Balance(balance(p))); }

    static void deposit(ServerPlayer p) {
        int n = p.getInventory().clearOrCountMatchingItems(s -> s.is(Items.DIAMOND), -1, p.inventoryMenu.getCraftSlots());
        if (n == 0) { Fx.err(p, "DIAMANTES", "No tenés diamantes en mano para depositar."); return; }
        change(p, n, "deposito");
        Fx.toast(p, Fx.CYAN, "DIAMANTES", "+" + n + " depositados. Saldo: " + balance(p));
        Fx.burst(p, net.minecraft.core.particles.ParticleTypes.GLOW, 12);
    }

    static void withdraw(ServerPlayer p) {
        int n = (int) Math.min(WITHDRAW_STEP, balance(p));
        if (n == 0 || !change(p, -n, "retiro")) { Fx.err(p, "DIAMANTES", "No tenés saldo para retirar."); return; }
        ItemStack s = new ItemStack(Items.DIAMOND, n);
        if (!p.getInventory().add(s)) p.drop(s, false);
        Fx.toast(p, Fx.CYAN, "DIAMANTES", "-" + n + " retirados. Saldo: " + balance(p));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        // the bank is gone: diamonds live in plots now. Give back anything that was deposited.
        long b = balance(p);
        if (b > 0 && change(p, -b, "devolucion-banco")) {
            int before = Loot.safeDiamonds(p);
            Ledger.record(p, "devolucion-banco", (int) Math.min(Integer.MAX_VALUE, b), before, (int) Math.min(Integer.MAX_VALUE, before + b), "ok", "saldo del banco viejo");
            for (long left = b; left > 0; left -= 64) { ItemStack s = new ItemStack(Items.DIAMOND, (int) Math.min(64, left)); if (!p.getInventory().add(s)) p.drop(s, false); }
            Fx.toast(p, Fx.CYAN, "DIAMANTES", "Se cerró el banco: te devolvimos " + b + " diamantes. Guardalos en tu parcela.");
        }
        sync(p);
    }
}
