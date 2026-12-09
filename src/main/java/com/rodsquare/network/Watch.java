package com.rodsquare.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Silent watch, it only records (Audit): diamonds that appear in someone's hands with nothing to account for them, and
 * mining that goes too straight to diamonds (x-ray). Thresholds here; tuned by watching, no automatic punishment.
 */
final class Watch {
    /** More than this many diamonds unaccounted for in 5 s: an alert. */
    static int JUMP = 16;
    /** X-ray: this many diamond ores with fewer than RATIO stone blocks mined per ore. */
    static int ORES = 12, RATIO = 40;

    /** Per player: {last total seen, diamonds accounted for since}. */
    static final Map<UUID, int[]> SEEN = new HashMap<>();
    /** Per player: {diamond ores, stone mined} in the pozo since the last alert. */
    static final Map<UUID, int[]> MINE = new HashMap<>();
    static final java.util.Set<UUID> BUSY = new java.util.HashSet<>();   // a container open: counting starts again when it closes

    static int total(ServerPlayer p) { return p.getInventory().countItem(Items.DIAMOND) + Loot.chestDiamonds(p, false); }
    static void explain(UUID u, int n) { int[] a = SEEN.get(u); if (a != null) a[1] += n; }
    static void rebase(ServerPlayer p) { SEEN.put(p.getUUID(), new int[]{total(p), 0}); }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 100 != 37) return;
        if (p.isCreative() || p.isSpectator() || BUSY.contains(p.getUUID())) { SEEN.remove(p.getUUID()); return; }
        int[] a = SEEN.get(p.getUUID());
        int now = total(p);
        if (a == null) { rebase(p); return; }
        int odd = now - a[0] - a[1];
        if (odd > JUMP) Audit.alert(p, 2, "diamantes-sin-origen", "tenía " + a[0] + ", ahora " + now + "; explicados " + a[1] + " (juntados, crafteados o dados por el servidor): " + odd + " sin origen en 5 s");
        SEEN.put(p.getUUID(), new int[]{now, 0});
    }

    @SubscribeEvent
    public static void pickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Post e) {
        if (e.getPlayer() instanceof ServerPlayer p && e.getOriginalStack().is(Items.DIAMOND)) explain(p.getUUID(), e.getOriginalStack().getCount() - e.getCurrentStack().getCount());
    }
    @SubscribeEvent
    public static void crafted(net.neoforged.neoforge.event.entity.player.PlayerEvent.ItemCraftedEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getCrafting().is(Items.DIAMOND)) explain(p.getUUID(), e.getCrafting().getCount() * 2);   // (shift-click crafts several: generous)
    }
    @SubscribeEvent
    public static void open(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open e) { if (!(e.getContainer() instanceof net.minecraft.world.inventory.InventoryMenu)) BUSY.add(e.getEntity().getUUID()); }
    @SubscribeEvent
    public static void close(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close e) { BUSY.remove(e.getEntity().getUUID()); if (e.getEntity() instanceof ServerPlayer p) rebase(p); }
    @SubscribeEvent
    public static void moved(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) { SEEN.remove(e.getEntity().getUUID()); }
    @SubscribeEvent
    public static void respawn(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) { SEEN.remove(e.getEntity().getUUID()); }
    @SubscribeEvent
    public static void out(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) { SEEN.remove(e.getEntity().getUUID()); BUSY.remove(e.getEntity().getUUID()); }

    /** In the pozo: diamond ores against the stone around them. */
    @SubscribeEvent
    public static void mined(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || !(e.getLevel() instanceof net.minecraft.world.level.Level l) || !Loot.inPozo(l)) return;
        var st = e.getState();
        int[] m = MINE.computeIfAbsent(p.getUUID(), k -> new int[2]);
        if (st.is(net.neoforged.neoforge.common.Tags.Blocks.ORES_DIAMOND)) {
            m[0]++;
            if (m[0] >= ORES && m[1] < m[0] * RATIO) {
                Audit.alert(p, 2, "posible-xray", m[0] + " menas de diamante con solo " + m[1] + " bloques de piedra picados (" + (m[1] / Math.max(1, m[0])) + " por mena; lo normal es varios cientos). Última en " + e.getPos().toShortString());
                m[0] = 0; m[1] = 0;
            }
        } else if (st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)) m[1]++;
    }
}
