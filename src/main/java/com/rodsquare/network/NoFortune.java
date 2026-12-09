package com.rodsquare.network;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** No Fortune (it gave diamonds twice over): it counts for nothing wherever the game asks, and it comes off whatever has it (a book with only it is a plain book). */
@EventBusSubscriber(modid = "network")
public final class NoFortune {
    @SubscribeEvent
    public static void level(GetEnchantmentLevelEvent e) {
        e.getEnchantments().removeIf(h -> h.is(Enchantments.FORTUNE));
    }

    @SubscribeEvent
    public static void off(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty() || !has(st)) continue;
            EnchantmentHelper.updateEnchantments(st, m -> m.removeIf(h -> h.is(Enchantments.FORTUNE)));
            if (st.is(Items.ENCHANTED_BOOK) && st.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()) inv.setItem(i, new ItemStack(Items.BOOK, st.getCount()));
            NetworkMod.LOG.info("[fortuna] se le sacó a {} ({})", p.getGameProfile().getName(), st.getHoverName().getString());
        }
    }

    static boolean has(ItemStack st) {
        for (var e : st.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).keySet()) if (e.is(Enchantments.FORTUNE)) return true;
        for (var e : st.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).keySet()) if (e.is(Enchantments.FORTUNE)) return true;
        return false;
    }
}
