package com.rodsquare.network.mixin;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The recipe book looks for each ingredient as a plain item, and every item here carries a mark of where it came from
 * (EL POZO or home, see Loot): with the mark it never matched, and the book could not lay a recipe out. The marks do
 * not count when it looks.
 */
@Mixin(Inventory.class)
public class InventoryMixin {
    @Shadow @Final public NonNullList<ItemStack> items;

    @Inject(method = "findSlotMatchingUnusedItem", at = @At("HEAD"), cancellable = true)
    private void network$plain(ItemStack want, CallbackInfoReturnable<Integer> cir) {
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty() || s.isDamaged() || s.isEnchanted() || s.has(DataComponents.CUSTOM_NAME) || !s.is(want.getItem())) continue;
            if (ItemStack.isSameItemSameComponents(want, plain(s))) { cir.setReturnValue(i); return; }
        }
        cir.setReturnValue(-1);
    }

    private static ItemStack plain(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d == null) return s;
        var t = d.copyTag();
        t.remove("network_risk"); t.remove("network_safe");
        ItemStack c = s.copy();
        if (t.isEmpty()) c.remove(DataComponents.CUSTOM_DATA); else c.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return c;
    }
}
