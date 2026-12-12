package com.rodsquare.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * EL POZO loop. Everything you get in the world (overworld, nether, end) is AT RISK: it drops if you die.
 * Back home, standing in your own lot, you pay 5 diamonds to SECURE the haul: risk becomes safe, progress is saved.
 * Safe items survive death; at-risk items can't be stored or placed inside plots until secured.
 */
public final class Loot extends SavedData {
    static final String RISK = "network_risk", SAFE = "network_safe";
    static final int FEE = 5;

    final Map<UUID, int[]> progress = new HashMap<>();   // expeditions secured, items secured, items lost, diamonds secured, deaths
    /** What you keep on dying (your saved things), until you are back: saved with the world, so a restart in between loses nothing. */
    final Map<UUID, net.minecraft.nbt.ListTag> kept = new HashMap<>();

    static Loot get(net.minecraft.server.MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Loot::new, (t, p) -> {
            Loot d = new Loot();
            CompoundTag g = t.getCompound("progress");
            for (String k : g.getAllKeys()) d.progress.put(UUID.fromString(k), g.getIntArray(k));
            CompoundTag kp = t.getCompound("kept");
            for (String k : kp.getAllKeys()) d.kept.put(UUID.fromString(k), kp.getList(k, 10));
            return d;
        }, null), "network_loot");
    }

    @Override
    public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
        CompoundTag g = new CompoundTag();
        progress.forEach((k, v) -> g.putIntArray(k.toString(), v));
        t.put("progress", g);
        CompoundTag kp = new CompoundTag();
        kept.forEach((k, v) -> kp.put(k.toString(), v));
        t.put("kept", kp);
        return t;
    }

    int[] of(UUID u) {
        int[] a = progress.computeIfAbsent(u, k -> new int[7]);
        if (a.length < 7) { a = java.util.Arrays.copyOf(a, 7); progress.put(u, a); }   // older saves had fewer counters; 5: diamonds in all (last seen), 6: diamonds spent
        return a;
    }

    // ------------------------------------------------------------------ a torch in the hand lights

    /** Where each player's light is (an invisible light block at their head, moved as they move). */
    static final Map<UUID, net.minecraft.core.GlobalPos> LIT = new HashMap<>();
    static final java.util.Set<net.minecraft.world.item.Item> GLOW = java.util.Set.of(net.minecraft.world.item.Items.TORCH, net.minecraft.world.item.Items.SOUL_TORCH, net.minecraft.world.item.Items.LANTERN, net.minecraft.world.item.Items.SOUL_LANTERN,
        net.minecraft.world.item.Items.GLOWSTONE, net.minecraft.world.item.Items.SEA_LANTERN, net.minecraft.world.item.Items.JACK_O_LANTERN, net.minecraft.world.item.Items.SHROOMLIGHT, net.minecraft.world.item.Items.LAVA_BUCKET, net.minecraft.world.item.Items.CAMPFIRE);

    static void dark(net.minecraft.server.MinecraftServer s, UUID u) {
        net.minecraft.core.GlobalPos g = LIT.remove(u);
        if (g == null) return;
        var l = s.getLevel(g.dimension());
        if (l != null && l.isLoaded(g.pos()) && l.getBlockState(g.pos()).is(net.minecraft.world.level.block.Blocks.LIGHT)) l.setBlock(g.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
    }

    static void torches(net.minecraft.server.MinecraftServer s) {
        if (s.getTickCount() % 3 != 0) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            boolean glow = !p.isSpectator() && (GLOW.contains(p.getMainHandItem().getItem()) || GLOW.contains(p.getOffhandItem().getItem()));
            net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(p.getX(), p.getEyeY(), p.getZ());
            net.minecraft.core.GlobalPos had = LIT.get(p.getUUID());
            if (glow && had != null && had.dimension() == p.level().dimension() && had.pos().equals(at)) continue;
            dark(s, p.getUUID());
            if (glow && p.level().getBlockState(at).isAir()) {
                p.level().setBlock(at, net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 13), 2);
                LIT.put(p.getUUID(), net.minecraft.core.GlobalPos.of(p.level().dimension(), at));
            }
        }
        LIT.keySet().removeIf(u -> { if (s.getPlayerList().getPlayer(u) != null) return false; var g = LIT.get(u); var l = s.getLevel(g.dimension()); if (l != null && l.isLoaded(g.pos()) && l.getBlockState(g.pos()).is(net.minecraft.world.level.block.Blocks.LIGHT)) l.setBlock(g.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); return true; });
    }

    // ------------------------------------------------------------------ tags

    static boolean has(ItemStack s, String k) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().contains(k);
    }

    /** 0.68.3: safe is no mark at all (only at-risk carries one), so a saved pile and a new one are the same item and stack. */
    static void mark(ItemStack s, String add, String remove) {
        if (SAFE.equals(add)) { clean(s); return; }
        CustomData.update(DataComponents.CUSTOM_DATA, s, t -> { t.remove(remove); t.putBoolean(add, true); });
    }

    /** Takes off both marks (and the custom data, if they were all it had). True if it changed. */
    static boolean clean(ItemStack s) {
        if (!has(s, SAFE) && !has(s, RISK)) return false;
        CustomData.update(DataComponents.CUSTOM_DATA, s, t -> { t.remove(SAFE); t.remove(RISK); });
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d != null && d.isEmpty()) s.remove(DataComponents.CUSTOM_DATA);
        return true;
    }

    /** Going down to the pozo: what you bring is yours, so it gets the safe mark there (it comes off back in the city). */
    @SubscribeEvent
    public static void down(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || !inPozo(p.level()) || inPozo(p.server.getLevel(e.getFrom()))) return;
        for (ItemStack s : all(p.getInventory())) if (!s.isEmpty() && !has(s, SAFE) && !has(s, RISK)) CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putBoolean(SAFE, true));
    }

    /** The old safe mark, from before 0.68.3: off, so old piles join the new ones. */
    static boolean unOld(ItemStack s) {
        if (!has(s, SAFE)) return false;
        CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.remove(SAFE));
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d != null && d.isEmpty()) s.remove(DataComponents.CUSTOM_DATA);
        return true;
    }

    static boolean inPozo(Level l) { return l.dimension() != Lobby.WORLD && l.dimension() != Plots.WORLD; }

    static List<ItemStack> all(Inventory inv) {
        List<ItemStack> out = new ArrayList<>(inv.items);
        out.addAll(inv.armor);
        out.addAll(inv.offhand);
        return out;
    }

    static int atRisk(ServerPlayer p) {
        int n = 0;
        for (ItemStack s : all(p.getInventory())) if (!s.isEmpty() && has(s, RISK)) n += 1;
        return n;
    }

    /** Once a second: what you hold in the pozo becomes at-risk unless it was secured; what you make at home is safe. */
    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        torches(e.getServer());
        if (e.getServer().getTickCount() % 20 != 7) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            if (p.isCreative() || p.isSpectator()) continue;
            boolean pozo = inPozo(p.level());
            for (ItemStack s : all(p.getInventory())) {   // in the pozo: unmarked is new (at risk); out of it, the safe mark comes off so piles join
                if (s.isEmpty()) continue;
                if (pozo) { if (!has(s, SAFE) && !has(s, RISK)) { mark(s, RISK, SAFE); tidy = true; } }
                else if (unOld(s)) tidy = true;
            }
            if (tidy) merge(p.getInventory().items);   // just marked: now it is the same as the pile you had, so they join (it sat apart: "no stackea")
            tidy = false;
        }
    }

    static boolean tidy;
    /** Piles of the very same thing, joined into the first that has room. */
    static void merge(List<ItemStack> l) {
        for (int i = 1; i < l.size(); i++) {
            ItemStack s = l.get(i);
            for (int j = 0; j < i && !s.isEmpty() && s.isStackable(); j++) {
                ItemStack t = l.get(j);
                if (t.isEmpty() || t.getCount() >= t.getMaxStackSize() || !ItemStack.isSameItemSameComponents(s, t)) continue;
                int n = Math.min(s.getCount(), t.getMaxStackSize() - t.getCount());
                t.grow(n); s.shrink(n);
            }
        }
    }

    /** In the city, what waits in a chest or an oven unmarked (smelted, come down a hopper) is marked as yours' is, so the two pile up. */
    @SubscribeEvent
    public static void open(PlayerContainerEvent.Open e) {
        if (e.getEntity() instanceof ServerPlayer cp && e.getContainer() instanceof net.minecraft.world.inventory.CraftingMenu
            && cp.pick(6, 0, false) instanceof net.minecraft.world.phys.BlockHitResult bh && cp.level().getBlockState(bh.getBlockPos()).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)) {   // a crafting table with stickers: they show on its window too
            java.util.List<Object> l = new java.util.ArrayList<>();
            for (var t : Stickers.get(cp.server).listAt(cp.level(), bh.getBlockPos())) { var c = (net.minecraft.nbt.CompoundTag) t; if (c.getInt("t") != 2) l.add(java.util.Map.of("k", c.getString("k"), "i", c.getInt("i"), "r", c.getFloat("r"))); }
            Net.send(cp, "craftSt", java.util.Map.of("l", l));
        }
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        boolean pozo = inPozo(p.level());
        for (var sl : e.getContainer().slots) {   // in the pozo, what lies in a chest is loot (at risk); in the city, old marks come off so the piles join
            ItemStack s = sl.getItem();
            if (sl.container == p.getInventory() || s.isEmpty()) continue;
            if (!pozo) unOld(s);
        }
    }

    /** What you pick up is marked before it lands in your inventory: unmarked, it would not merge with the stack you already carry (one log per slot). */
    @SubscribeEvent
    public static void pickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return;
        ItemStack s = e.getItemEntity().getItem();
        if (s.isEmpty()) return;
        if (inPozo(p.level())) { if (!has(s, SAFE) && !has(s, RISK)) mark(s, RISK, SAFE); }
        else unOld(s);
    }

    // ------------------------------------------------------------------ securing

    /** Standing in your own lot: pay the extraction fee and everything at risk becomes yours for good. */
    static void secure(ServerPlayer p) {
        Plots d = Plots.get(p.server);
        Long k = p.level().dimension() == Plots.WORLD ? Plots.lotAt(p.blockPosition()) : null;
        if (k == null || !Plots.owns(p.server, p.getUUID(), d.lots.get(k))) { Fx.err(p, "GUARDAR", "Para guardar tenés que estar dentro de tu parcela."); return; }
        int n = atRisk(p);
        if (n == 0) { Fx.err(p, "GUARDAR", "No tenés nada sin guardar: todo lo que llevás ya es tuyo."); return; }
        keep(p, n);
    }

    /** Back in the city: what you brought from the pozo is yours at once (it stacks with the rest, goes in your chests, builds). */
    @SubscribeEvent
    public static void home(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 11 || p.level().dimension() != Plots.WORLD) return;
        int n = atRisk(p);
        if (n > 0) keep(p, n);
    }

    static void keep(ServerPlayer p, int n) {
        int dia = 0;
        for (ItemStack s : all(p.getInventory())) if (!s.isEmpty() && has(s, RISK)) { if (s.is(net.minecraft.world.item.Items.DIAMOND)) dia += s.getCount(); mark(s, SAFE, RISK); }
        Loot l = get(p.server);
        int[] pr = l.of(p.getUUID());
        pr[0]++; pr[1] += n; pr[3] += dia;
        l.setDirty();
        Net.send(p, "secured", java.util.Map.of("n", n, "exp", pr[0]));
        Fx.toast(p, Fx.BONE, "GUARDADO", n + (n == 1 ? " objeto guardado" : " objetos guardados") + ". Viaje " + pr[0] + " completo: ya podés mejorar tu casa.");
        Fx.sound(p, net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.8f, 1.3f);
        Plots.sync(p);
    }

    // ------------------------------------------------------------------ death

    /** Safe things stay with you; at-risk things fall where you died. */
    @SubscribeEvent
    public static void drops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        List<ItemStack> keep = new ArrayList<>();
        e.getDrops().removeIf((ItemEntity it) -> {
            if (has(it.getItem(), SAFE) || !inPozo(p.level()) && !has(it.getItem(), RISK)) { keep.add(it.getItem().copy()); return true; }
            return false;
        });
        if (keep.isEmpty()) return;
        Loot d = get(p.server);
        net.minecraft.nbt.ListTag l = d.kept.computeIfAbsent(p.getUUID(), k -> new net.minecraft.nbt.ListTag());   // (two deaths before coming back: both kept)
        for (ItemStack s : keep) l.add(s.save(p.registryAccess()));
        d.setDirty();
        Persist.save(p); p.server.overworld().getDataStorage().save();   // now, both: the body (already emptied) and the list. Saved apart, a crash between them gave the items twice
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        int lost = 0;
        for (ItemStack s : all(p.getInventory())) if (!s.isEmpty() && (has(s, RISK) || inPozo(p.level()) && !has(s, SAFE))) lost += s.getCount();
        Loot l = get(p.server);
        int[] pr = l.of(p.getUUID());
        pr[2] += lost; pr[4]++;
        l.setDirty();
        Net.send(p, "died", java.util.Map.of("lost", lost, "pozo", inPozo(p.level())));
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone e) {
        if (!e.isWasDeath() || !(e.getEntity() instanceof ServerPlayer p)) return;
        Loot d = get(p.server);
        net.minecraft.nbt.ListTag keep = d.kept.remove(p.getUUID());
        if (keep == null) return;
        d.setDirty();
        for (int i = 0; i < keep.size(); i++) { ItemStack s = ItemStack.parseOptional(p.registryAccess(), keep.getCompound(i)); if (!s.isEmpty() && !p.getInventory().add(s)) p.drop(s, false); }
        var srv = p.server;   // given and taken off the list together, once the respawned player is in the list
        srv.tell(new net.minecraft.server.TickTask(srv.getTickCount() + 1, () -> { ServerPlayer np = srv.getPlayerList().getPlayer(p.getUUID()); if (np != null) Persist.save(np); srv.overworld().getDataStorage().save(); }));
    }

    // ------------------------------------------------------------------ rules inside plots

    /** At-risk items can't be parked in a chest at home: that's what the fee is for. */
    @SubscribeEvent
    public static void close(PlayerContainerEvent.Close e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.level().dimension() != Plots.WORLD || e.getContainer() instanceof InventoryMenu) return;
        Long here = Plots.lotAt(p.blockPosition());
        boolean home = here != null && Plots.owns(p.server, p.getUUID(), Plots.get(p.server).lots.get(here));
        int back = 0, kept = 0, dia = 0;
        for (Slot slot : e.getContainer().slots) {
            if (slot.container instanceof Inventory) continue;
            ItemStack s = slot.getItem();
            if (s.isEmpty() || !has(s, RISK)) continue;
            if (home) { if (s.is(Items.DIAMOND)) dia += s.getCount(); mark(s, SAFE, RISK); kept++; slot.setChanged(); continue; }   // in a chest at home: it is saved, no button needed
            ItemStack out = s.copy();
            slot.set(ItemStack.EMPTY);
            if (!p.getInventory().add(out)) p.drop(out, false);
            back++;
        }
        if (kept > 0) {
            Loot l = get(p.server);
            int[] pr = l.of(p.getUUID());
            pr[1] += kept; pr[3] += dia;
            l.setDirty();
            Fx.toast(p, Fx.BONE, "GUARDADO", kept + (kept == 1 ? " cosa guardada" : " cosas guardadas") + " en tu cofre: ya son tuyas.");
        }
        if (back > 0) Fx.err(p, "SIN GUARDAR", "Lo que traés del exterior se guarda en los cofres de tu parcela: este cofre no es de tu casa.");
    }

    @SubscribeEvent
    public static void place(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.level().dimension() != Plots.WORLD) return;
        for (ItemStack s : new ItemStack[]{p.getMainHandItem(), p.getOffhandItem()})
            if (s.getItem() instanceof BlockItem bi && bi.getBlock() == e.getPlacedBlock().getBlock() && has(s, RISK)) {
                e.setCanceled(true);
                Fx.err(p, "SIN GUARDAR", "Guardá lo que trajiste antes de construir con eso.");
                return;
            }
    }

    /** Ender chests would be free, invisible extraction: off. */
    @SubscribeEvent
    public static void ender(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel().getBlockState(e.getPos()).is(Blocks.ENDER_CHEST)) {
            e.setCanceled(true);
            if (e.getEntity() instanceof ServerPlayer p) Fx.err(p, "NETWORK", "Los cofres de ender están cerrados: lo que traés se guarda en tu casa.");
        }
    }

    /** Crafting with at-risk ingredients gives an at-risk result. */
    @SubscribeEvent
    public static void crafted(PlayerEvent.ItemCraftedEvent e) {
        if (e.getCrafting().getMaxStackSize() == 1 && e.getEntity() != null)   // (what does not stack: tools, weapons, armour; the name goes with it to whoever gets it)
            CustomData.update(DataComponents.CUSTOM_DATA, e.getCrafting(), t -> t.putString("network_owner", e.getEntity().getGameProfile().getName()));
        if ((e.getCrafting().getMaxStackSize() == 1 || e.getCrafting().is(net.minecraft.world.item.Items.CRAFTING_TABLE)) && e.getEntity() instanceof ServerPlayer sp) Stickers.dress(sp, e.getCrafting());
        var inv = e.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++)
            if (has(inv.getItem(i), RISK)) { mark(e.getCrafting(), RISK, SAFE); return; }
    }

    /** Diamonds you can spend on upgrades: secured ones only. */
    /** Saved diamonds: the ones you carry that are not from the pozo, and (0.60) the ones in the chests on your lots. */
    static int safeDiamonds(ServerPlayer p) { return invSafe(p) + chestDiamonds(p, false); }
    static int invSafe(ServerPlayer p) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(Items.DIAMOND) && !has(s, RISK)) n += s.getCount();
        return n;
    }

    /** Last count of each player's chest diamonds, for when the chunks of a lot are not loaded. */
    static final java.util.Map<java.util.UUID, java.util.Map<Long, Integer>> CHESTS = new java.util.HashMap<>();

    /** The containers on your lots (your clan's too, the ones that are yours there), with what to do with each. */
    static void eachChest(ServerPlayer p, boolean load, java.util.function.BiConsumer<Long, net.minecraft.world.Container> f) {
        var s = p.server;
        var l = s.getLevel(Plots.WORLD);
        if (l == null) return;
        Plots d = Plots.get(s);
        java.util.UUID me = p.getUUID(), clan = Plots.clanOf(s, me);
        for (var en : d.lots.entrySet()) {
            boolean mine = me.equals(en.getValue());
            if (!mine && (clan == null || !clan.equals(en.getValue()))) continue;
            long k = en.getKey();
            int x0 = Plots.lotX(Plots.ki(k)), z0 = Plots.lotZ(Plots.kj(k));
            for (int cx = x0 >> 4; cx <= (x0 + Plots.LOT - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + Plots.LOT - 1) >> 4; cz++) {
                net.minecraft.world.level.chunk.LevelChunk ch = load ? l.getChunk(cx, cz) : l.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) { f.accept(k, null); continue; }   // not loaded: the last count stands
                for (var be : ch.getBlockEntities().values()) {
                    var bp = be.getBlockPos();
                    if (bp.getX() < x0 || bp.getX() >= x0 + Plots.LOT || bp.getZ() < z0 || bp.getZ() >= z0 + Plots.LOT || !(be instanceof net.minecraft.world.Container c) || c.getContainerSize() == 0) continue;   // (a piece of furniture with no room inside is not a chest)
                    var pd = be.getPersistentData();
                    boolean own = pd.hasUUID(Plots.CHEST) ? pd.getUUID(Plots.CHEST).equals(me) : mine;
                    if (own) f.accept(k, c);
                }
            }
        }
    }

    static int chestDiamonds(ServerPlayer p, boolean load) {
        java.util.Map<Long, Integer> now = new java.util.HashMap<>(), last = CHESTS.getOrDefault(p.getUUID(), java.util.Map.of());
        java.util.Set<Long> unknown = new java.util.HashSet<>();
        eachChest(p, load, (k, c) -> {
            if (c == null) { unknown.add(k); return; }
            int n = 0;
            for (int i = 0; i < c.getContainerSize(); i++) { ItemStack st = c.getItem(i); if (st.is(Items.DIAMOND) && !has(st, RISK)) n += st.getCount(); }
            now.merge(k, n, Integer::sum);
        });
        for (Long k : unknown) if (!now.containsKey(k)) now.put(k, last.getOrDefault(k, 0));
        CHESTS.put(p.getUUID(), now);
        int t = 0;
        for (int v : now.values()) t += v;
        return t;
    }

    /** Every 5 s: how many diamonds your chests hold, for the count on screen. */
    @SubscribeEvent
    public static void chestSync(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer p && p.tickCount % 100 == 0) {
            int c = chestDiamonds(p, false);
            Net.send(p, "chestDia", java.util.Map.of("n", c));
            Loot d = get(p.server);
            int[] a = d.of(p.getUUID()), t = {p.getInventory().countItem(Items.DIAMOND) + c};
            if (a[5] != t[0]) { a[5] = t[0]; d.setDirty(); }   // diamonds in all, for the ranking (kept for when they are offline)
        }
    }

    /** Takes up to n diamonds out of your chests; how many it took. */
    static int takeChests(ServerPlayer p, int n) {
        int[] left = {n};
        eachChest(p, true, (k, c) -> {
            if (c == null || left[0] <= 0) return;
            for (int i = 0; i < c.getContainerSize() && left[0] > 0; i++) {
                ItemStack st = c.getItem(i);
                if (!st.is(Items.DIAMOND) || has(st, RISK)) continue;
                int t = Math.min(left[0], st.getCount());
                st.shrink(t); left[0] -= t;
                c.setChanged();
            }
        });
        chestDiamonds(p, false);
        if (left[0] < n) Persist.chests = true;   // (saved with the chunks, together with the purchase)
        return n - left[0];
    }

    /** The diamonds on screen, right after a payment (not at the next tab). */
    static void tell(ServerPlayer p) { Net.send(p, "dia", java.util.Map.of("safe", safeDiamonds(p), "have", p.getInventory().countItem(Items.DIAMOND), "chest", chestDiamonds(p, false))); }
    /** Diamonds spent (lots, sizes, shop, capsules, flats, the clan): for the ranking. */
    static void spent(ServerPlayer p, int n) { if (n <= 0) return; Loot d = get(p.server); d.of(p.getUUID())[6] += n; d.setDirty(); }

    /** Pays n saved diamonds: what you carry first, then from the chests on your lots. */
    static boolean paySafe(ServerPlayer p, int n) {
        int inv = invSafe(p), before = inv + chestDiamonds(p, true);
        if (n < 0) { Ledger.record(p, "pago", -n, before, before, "rechazado", "monto negativo"); return false; }
        if (before < n) { Ledger.record(p, "pago", -n, before, before, "rechazado", "no alcanza"); return false; }
        spent(p, n);
        int fromInv = Math.min(inv, n);
        int took = fromInv > 0 ? p.getInventory().clearOrCountMatchingItems(s -> s.is(Items.DIAMOND) && !has(s, RISK), fromInv, p.inventoryMenu.getCraftSlots()) : 0;
        if (n > took) took += takeChests(p, n - took);
        Ledger.record(p, "pago", -n, before, before - took, took == n ? "ok" : "incompleto", took == n ? "guardados (encima y cofres)" : "se cobraron " + took + " de " + n);
        if (took != n) Audit.alert(p, 3, "cobro-incompleto", "se cobraron " + took + " de " + n + " diamantes guardados");
        tell(p);
        return true;
    }
}
