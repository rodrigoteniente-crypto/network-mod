package com.rodsquare.network;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** No Nether and no End (so no dragon): portals do not light, and nothing goes through one. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "network")
public final class NoNether {
    @SubscribeEvent
    public static void travel(EntityTravelToDimensionEvent e) {
        if (e.getDimension() != Level.NETHER && e.getDimension() != Level.END) return;
        e.setCanceled(true);
        if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p && p.tickCount % 40 == 0) Fx.err(p, "CERRADO", "El Nether y el End están cerrados en NETWORK.");
    }

    @SubscribeEvent
    public static void portal(BlockEvent.PortalSpawnEvent e) { e.setCanceled(true); }
}
