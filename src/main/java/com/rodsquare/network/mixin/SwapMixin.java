package com.rodsquare.network.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Asked for: dropping a smaller pile on a full pile of the same thing swaps them (Minecraft does nothing), so you
 * pick up the bigger one. Runs on both sides, so the game and the server agree.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class SwapMixin {
    @Shadow public abstract ItemStack getCarried();
    @Shadow public abstract void setCarried(ItemStack s);
    @Shadow public abstract Slot getSlot(int i);
    @Shadow public net.minecraft.core.NonNullList<Slot> slots;

    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void network$swap(int slotId, int button, ClickType type, Player player, CallbackInfo ci) {
        if (type != ClickType.PICKUP || button != 0 || slotId < 0 || slotId >= slots.size()) return;
        Slot slot = getSlot(slotId);
        ItemStack in = slot.getItem(), hand = getCarried();
        if (in.isEmpty() || hand.isEmpty() || !ItemStack.isSameItemSameComponents(in, hand)) return;
        if (in.getCount() < slot.getMaxStackSize(in) || hand.getCount() >= in.getCount()) return;   // only onto a full pile, and only to take the bigger
        if (!slot.mayPickup(player) || !slot.mayPlace(hand)) return;
        slot.setByPlayer(hand.copy());
        setCarried(in.copy());
        slot.setChanged();
        ci.cancel();
    }
}
