package com.rodsquare.network;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

/** Sit on any bottom-half stair: an invisible marker the player rides, removed on dismount. */
public final class Seats {
    static final String TAG = "network_seat";

    static boolean sit(ServerPlayer p, BlockPos pos) {
        var st = p.level().getBlockState(pos);
        if (!(st.getBlock() instanceof StairBlock) || st.getValue(StairBlock.HALF) != Half.BOTTOM || p.isPassenger()) return false;
        ArmorStand s = new ArmorStand(EntityType.ARMOR_STAND, p.level());
        s.setPos(pos.getX() + 0.5, pos.getY() - 0.2, pos.getZ() + 0.5);
        s.setInvisible(true); s.setNoGravity(true); s.setInvulnerable(true); s.setSilent(true);
        s.addTag(TAG);
        ((ServerLevel) p.level()).addFreshEntity(s);
        return p.startRiding(s, true);
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent e) {
        if (e.isDismounting() && e.getEntityBeingMounted() != null && e.getEntityBeingMounted().getTags().contains(TAG)) e.getEntityBeingMounted().discard();
    }
}
