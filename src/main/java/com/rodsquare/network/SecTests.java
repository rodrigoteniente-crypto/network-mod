package com.rodsquare.network;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;

/**
 * CI only: each security fix played against the server as the attack would, in the test world. One log line each:
 * "sec test NAME: PASS|FAIL ...". (Run from ShotRunner, on the server thread, with the test player.)
 */
final class SecTests {
    static int pass, fail;

    static void check(String name, boolean ok, String detail) {
        if (ok) pass++; else fail++;
        NetworkMod.LOG.info("sec test {}: {} {}", name, ok ? "PASS" : "FAIL", detail);
    }

    static void run(MinecraftServer s, ServerPlayer p) {
        var mode = p.gameMode.getGameModeForPlayer();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Plots.AS_PLAYER.add(p.getUUID());   // tested as a player, not as the admin
        try { bank(s, p); } catch (Exception e) { check("banco", false, e.toString()); }
        try { downloads(s, p); } catch (Exception e) { check("descargas", false, e.toString()); }
        try { lots(s, p); } catch (Exception e) { check("parcela-ajena", false, e.toString()); }
        try { capsule(s, p); } catch (Exception e) { check("capsula", false, e.toString()); }
        try {   // a fluid: inside a lot yes, from the lot to the street beside it no, along the street yes
            var cl = s.getLevel(Plots.WORLD);
            var in = new net.minecraft.core.BlockPos(Plots.lotX(0) + 15, 70, Plots.lotZ(0) + 63);
            boolean inside = Plots.flows(cl, in, in.west()), out = Plots.flows(cl, in, in.south()), street = Plots.flows(cl, in.south(), in.south(2));
            check("fluidos", inside && !out && street, "dentro del lote " + inside + ", del lote a la calle " + out + ", por la calle " + street);
        } catch (Exception e) { check("fluidos", false, e.toString()); }
        try { kept(s, p); } catch (Exception e) { check("muerte-guardado", false, e.toString()); }
        try { ledger(s, p); } catch (Exception e) { check("ledger", false, e.toString()); }
        try { watch(s, p); } catch (Exception e) { check("vigilancia", false, e.toString()); }
        Plots.AS_PLAYER.remove(p.getUUID());
        p.setGameMode(mode);
        NetworkMod.LOG.info("sec test TOTAL: {} pass, {} fail", pass, fail);
    }

    /** #1: the closed bank. Before: DEPOSIT took every diamond into a balance, WITHDRAW gave them back new, anywhere. */
    static void bank(MinecraftServer s, ServerPlayer p) {
        p.getInventory().add(new ItemStack(Items.DIAMOND, 7));
        int before = p.getInventory().countItem(Items.DIAMOND);
        long bal = Economy.balance(p);
        NetworkMod.action(p, NetworkMod.DEPOSIT, "");
        NetworkMod.action(p, NetworkMod.WITHDRAW, "");
        check("banco", p.getInventory().countItem(Items.DIAMOND) == before && Economy.balance(p) == bal, "diamantes " + before + " -> " + p.getInventory().countItem(Items.DIAMOND) + ", saldo " + bal + " -> " + Economy.balance(p));
    }

    /** #2: downloads. Before: no limit on asking the server for a file again and again. */
    static void downloads(MinecraftServer s, ServerPlayer p) {
        Media.DOWN.remove(p.getUUID()); Media.RECENT.remove(p.getUUID());
        int ok = 0;
        for (int i = 0; i < 80; i++) if (Media.budget(p, "test" + i, 1000)) ok++;
        boolean same = Media.budget(p, "test0", 1000);
        Media.DOWN.remove(p.getUUID()); Media.RECENT.remove(p.getUUID());
        boolean first = Media.budget(p, "big", 30_000_000L), second = Media.budget(p, "big2", 30_000_000L);
        Media.DOWN.remove(p.getUUID()); Media.RECENT.remove(p.getUUID());
        check("descargas", ok == Media.FILES_MIN && !same && first && !second, ok + " de 80 pasaron (tope " + Media.FILES_MIN + "), repetido " + same + ", 30 MB + 30 MB: " + first + "/" + second);
    }

    /** #7 and #8: someone else's lot. Before: a chest minecart there opened from the street; a left click there went through. */
    static void lots(MinecraftServer s, ServerPlayer p) {
        ServerLevel l = s.getLevel(Plots.WORLD);
        Plots d = Plots.get(s);
        long k = Plots.key(5, -7);
        java.util.UUID stranger = java.util.UUID.nameUUIDFromBytes("sec-test-owner".getBytes());
        java.util.UUID was = d.lots.put(k, stranger);
        try {
            BlockPos at = new BlockPos(Plots.lotX(5) + 8, Plots.GROUND + 1, Plots.lotZ(-7) + 8);
            var cart = new net.minecraft.world.entity.vehicle.MinecartChest(l, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            l.addFreshEntity(cart);
            var ev = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(p, net.minecraft.world.InteractionHand.MAIN_HAND, cart);
            NeoForge.EVENT_BUS.post(ev);
            var hit = new net.neoforged.neoforge.event.entity.player.AttackEntityEvent(p, cart);
            NeoForge.EVENT_BUS.post(hit);
            cart.discard();
            var punch = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock(p, at.below(), net.minecraft.core.Direction.UP, net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START);
            NeoForge.EVENT_BUS.post(punch);
            check("parcela-ajena", ev.isCanceled() && hit.isCanceled() && punch.isCanceled(), "abrir carro con cofre cancelado " + ev.isCanceled() + ", romperlo " + hit.isCanceled() + ", click izquierdo " + punch.isCanceled());
        } finally { if (was == null) d.lots.remove(k); else d.lots.put(k, was); }
    }

    /** #10: a capsule opens once. Before: a copy of an opened one gave another prize. */
    static void capsule(MinecraftServer s, ServerPlayer p) {
        Stickers d = Stickers.get(s);
        int n = 900000 + p.getRandom().nextInt(9999);
        var c = new net.minecraft.nbt.CompoundTag();
        c.putInt("n", n); c.putInt("id", 1);   // already opened
        d.log.add(c);
        ItemStack cap = new ItemStack(Items.PAPER);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, cap, t -> t.putInt(Stickers.CAPSULE, n));
        int slot = p.getInventory().getFreeSlot();
        p.getInventory().setItem(slot, cap);
        int stickers = count(p);
        Stickers.msg(p, "stOpenCap", com.google.gson.JsonParser.parseString("{\"slot\":" + slot + "}").getAsJsonObject());
        boolean gone = p.getInventory().getItem(slot).isEmpty(), none = count(p) == stickers;
        d.log.remove(c);
        check("capsula", gone && none, "cápsula repetida quitada " + gone + ", sin premio " + none);
    }
    /** Etapa 2: every payment on the ledger, the chain catches a changed line, a negative payment is refused, and the save follows. */
    static void ledger(MinecraftServer s, ServerPlayer p) throws Exception {
        p.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        long seq0 = Ledger.seq;
        Persist.pending = false;
        boolean neg = Plots.pay(p, -5);
        int before = p.getInventory().countItem(Items.DIAMOND);
        boolean paid = Plots.pay(p, 2);
        boolean saved = Persist.pending;
        boolean less = p.getInventory().countItem(Items.DIAMOND) == before - 2;
        boolean whole = Ledger.verify(s) == null;
        var f = Ledger.file(s);
        String orig = java.nio.file.Files.readString(f);
        String bent = orig.replaceFirst("\"amount\":-2", "\"amount\":-1");
        java.nio.file.Files.writeString(f, bent);
        String caught = Ledger.verify(s);
        java.nio.file.Files.writeString(f, orig);
        boolean back = Ledger.verify(s) == null;
        check("ledger", !neg && paid && less && saved && Ledger.seq == seq0 + 2 && whole && caught != null && back,
            "negativo rechazado " + !neg + ", pago " + paid + " (-2: " + less + "), 2 líneas nuevas " + (Ledger.seq - seq0) + ", guardado pedido " + saved + ", cadena entera " + whole + ", línea cambiada detectada: " + caught);
    }

    /** Etapa 2: diamonds that appear from nowhere, and mining straight to diamonds, leave an alert. */
    static void watch(MinecraftServer s, ServerPlayer p) {
        Watch.BUSY.remove(p.getUUID());
        Watch.rebase(p);
        Audit.last = "";
        p.getInventory().add(new ItemStack(Items.DIAMOND, 40));   // as a dupe would: no pickup, no craft, no server
        p.tickCount = 137;
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));
        boolean jump = Audit.last.equals("diamantes-sin-origen");
        Audit.last = "";
        Watch.MINE.remove(p.getUUID());
        var ow = s.overworld();
        for (int i = 0; i < Watch.ORES; i++) Watch.mined(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(ow, new BlockPos(0, -50, i), net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), p));
        boolean xray = Audit.last.equals("posible-xray");
        check("vigilancia", jump && xray, "40 diamantes sin origen avisados " + jump + ", " + Watch.ORES + " menas sin piedra avisadas " + xray);
    }

    static int count(ServerPlayer p) { int n = 0; for (int i = 0; i < 36; i++) if (Stickers.data(p.getInventory().getItem(i)).contains(Stickers.STICKER)) n++; return n; }

    /** #5: what you keep on dying is saved with the world. Before: only in memory, a restart before respawning lost it. */
    static void kept(MinecraftServer s, ServerPlayer p) {
        Loot d = Loot.get(s);
        var l = new net.minecraft.nbt.ListTag();
        l.add(new ItemStack(Items.DIAMOND, 3).save(p.registryAccess()));
        java.util.UUID u = java.util.UUID.nameUUIDFromBytes("sec-test-dead".getBytes());
        d.kept.put(u, l);
        var tag = d.save(new net.minecraft.nbt.CompoundTag(), p.registryAccess());
        d.kept.remove(u);
        var back = tag.getCompound("kept").getList(u.toString(), 10);
        ItemStack it = back.isEmpty() ? ItemStack.EMPTY : ItemStack.parseOptional(p.registryAccess(), back.getCompound(0));
        check("muerte-guardado", it.is(Items.DIAMOND) && it.getCount() == 3, "se guarda y vuelve: " + it);
    }
}
