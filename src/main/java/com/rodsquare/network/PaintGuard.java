package com.rodsquare.network;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** A painting's menu (its image, its frame) opens only for the owner of the lot it hangs on, and for staff: not in the lobby nor the other worlds. The server refuses the edits too. */
@EventBusSubscriber(modid = "network", value = Dist.CLIENT)
final class PaintGuard {
    @SubscribeEvent
    static void open(ScreenEvent.Opening e) {
        if (e.getNewScreen() == null || !e.getNewScreen().getClass().getName().equals("net.conczin.immersive_paintings.client.gui.ImmersivePaintingScreen")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.hasPermissions(2)) return;
        if (mc.level.dimension() == Plots.WORLD) {
            if (mc.hitResult instanceof EntityHitResult h && (mine(h.getEntity().blockPosition()) || h.getEntity() instanceof net.minecraft.world.entity.decoration.HangingEntity he && mine(he.getPos()))) return;
            if (mc.hitResult instanceof BlockHitResult b && (mine(b.getBlockPos()) || mine(b.getBlockPos().relative(b.getDirection())))) return;   // (just hung: it is the wall you aim at)
        }
        e.setCanceled(true);
        mc.player.displayClientMessage(Component.literal("Ese cuadro no es tuyo: no se puede cambiar.").withColor(0xE00000), true);
    }

    /** The lot there is yours (or your clan's), by the lot map the server sends: "i,j,kind,…;" and kind 0 is yours. */
    static boolean mine(BlockPos pos) {
        Long k = Plots.lotAt(pos);
        if (k == null) return false;
        String i = Integer.toString(Plots.ki(k)), j = Integer.toString(Plots.kj(k));
        for (String r : NetworkMod.clientLots.split("H", 2)[0].split(";")) {
            String[] f = r.split(",");
            if (f.length > 2 && f[0].equals(i) && f[1].equals(j)) return f[2].equals("0");
        }
        return false;
    }
}
