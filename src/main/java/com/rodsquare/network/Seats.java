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
        var t = new net.minecraft.nbt.CompoundTag(); t.putBoolean("Marker", true); t.putBoolean("Invisible", true); t.putBoolean("NoGravity", true);
        s.readAdditionalSaveData(t);   // a marker has no height: you sit on the step, not on top of a whole armor stand (that left you floating a block up)
        s.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        s.setInvisible(true); s.setNoGravity(true); s.setInvulnerable(true); s.setSilent(true);
        s.addTag(TAG);
        ((ServerLevel) p.level()).addFreshEntity(s);
        return p.startRiding(s, true);
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent e) {
        var seat = e.getEntityBeingMounted();
        // removing the seat inside its own dismount event recurses; do it on the next tick
        if (e.isDismounting() && seat != null && seat.getTags().contains(TAG) && !seat.isRemoved() && seat.level() instanceof ServerLevel l)
            l.getServer().execute(() -> { if (!seat.isRemoved()) seat.discard(); });
    }
}
