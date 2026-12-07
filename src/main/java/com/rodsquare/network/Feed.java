package com.rodsquare.network;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What everybody is doing, for the ticker around the square: who picked up what (summed over a few seconds, so a
 * stack of dirt is one line), what they made, who died, who got an achievement, who came in or left. No places, only names.
 * Each line: {n: name, v: what happened (a, c, d, l, in, out), q: how many, i: item id or the achievement's title}.
 */
public final class Feed {
    static final int KEEP = 40;
    static final ArrayDeque<Map<String, Object>> LAST = new ArrayDeque<>();
    /** Pickups waiting to be summed: "name|item" -> count. */
    static final Map<String, Integer> PENDING = new LinkedHashMap<>();

    static void add(MinecraftServer s, String name, String v, int q, String i) {
        Map<String, Object> e = Map.of("n", name, "v", v, "q", q, "i", i);
        LAST.addLast(e); while (LAST.size() > KEEP) LAST.removeFirst();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) Net.send(p, "feed", Map.of("l", List.of(e)));
    }
    static String id(ItemStack st) { return BuiltInRegistries.ITEM.getKey(st.getItem()).toString(); }

    @SubscribeEvent
    public static void pickup(ItemEntityPickupEvent.Post e) {
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        int n = e.getOriginalStack().getCount() - e.getCurrentStack().getCount();
        if (n > 0) PENDING.merge(p.getGameProfile().getName() + "|" + id(e.getOriginalStack()), n, Integer::sum);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (PENDING.isEmpty() || e.getServer().getTickCount() % 100 != 0) return;
        var all = new LinkedHashMap<>(PENDING); PENDING.clear();
        all.forEach((k, n) -> { int b = k.indexOf('|'); add(e.getServer(), k.substring(0, b), "a", n, k.substring(b + 1)); });
    }

    @SubscribeEvent
    public static void crafted(PlayerEvent.ItemCraftedEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !e.getCrafting().isEmpty()) add(p.server, p.getGameProfile().getName(), "c", e.getCrafting().getCount(), id(e.getCrafting()));
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) add(p.server, p.getGameProfile().getName(), "d", 0, "");
    }

    @SubscribeEvent
    public static void advancement(AdvancementEvent.AdvancementEarnEvent e) {
        var d = e.getAdvancement().value().display();
        if (e.getEntity() instanceof ServerPlayer p && d.isPresent() && d.get().shouldAnnounceChat()) add(p.server, p.getGameProfile().getName(), "l", 0, d.get().getTitle().getString());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Net.send(p, "feed", Map.of("l", List.copyOf(LAST), "all", true));
        add(p.server, p.getGameProfile().getName(), "in", 0, "");
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) add(p.server, p.getGameProfile().getName(), "out", 0, "");
    }
}
