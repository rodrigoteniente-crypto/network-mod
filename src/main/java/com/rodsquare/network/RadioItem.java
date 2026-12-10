package com.rodsquare.network;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The radio as a thing: in your hand, click in the air for its menu; against the floor, it is left there. */
public class RadioItem extends BlockItem {
    public RadioItem(net.minecraft.world.level.block.Block b, Properties p) { super(b, p); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && !level.isClientSide && p instanceof ServerPlayer sp) Radios.open(sp, null);
        return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand), level.isClientSide);
    }
}
