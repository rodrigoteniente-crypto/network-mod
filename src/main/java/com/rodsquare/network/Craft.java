package com.rodsquare.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Blocks;

/**
 * Crafting from the recipe list: the server re-checks everything (recipe exists, grid size allowed,
 * ingredients really in the inventory), takes them, returns containers (buckets) and gives the result.
 * 3x3 recipes need a crafting table within 5 blocks; 2x2 work anywhere.
 */
public final class Craft {
    static boolean nearTable(ServerPlayer p) {
        BlockPos c = p.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(c.offset(-5, -3, -5), c.offset(5, 3, 5)))
            if (p.level().getBlockState(b).is(Blocks.CRAFTING_TABLE)) return true;
        return false;
    }

    static boolean small(CraftingRecipe r) {
        if (r instanceof ShapedRecipe s) return s.getWidth() <= 2 && s.getHeight() <= 2;
        return r.getIngredients().size() <= 4;
    }

    static void craft(ServerPlayer p, String id, int times) {
        var holder = p.server.getRecipeManager().byKey(ResourceLocation.parse(id));
        if (holder.isEmpty() || !(holder.get().value() instanceof CraftingRecipe r) || r.isSpecial()) return;
        if (!small(r) && !nearTable(p)) { Fx.err(p, "FABRICAR", "Esta receta necesita una mesa de crafteo cerca."); return; }
        var inv = p.getInventory();
        int made = 0;
        for (int t = 0; t < Math.max(1, Math.min(times, 64)); t++) {
            // plan: one inventory slot per ingredient, without touching anything yet
            List<Integer> slots = new ArrayList<>();
            int[] left = new int[inv.items.size()];
            for (int i = 0; i < left.length; i++) left[i] = inv.items.get(i).getCount();
            boolean ok = true;
            for (Ingredient ing : r.getIngredients()) {
                if (ing.isEmpty()) continue;
                int found = -1;
                for (int i = 0; i < left.length && found < 0; i++) if (left[i] > 0 && ing.test(inv.items.get(i))) found = i;
                if (found < 0) { ok = false; break; }
                left[found]--;
                slots.add(found);
            }
            if (!ok) break;
            boolean risk = false;
            List<ItemStack> remains = new ArrayList<>();
            for (int i : slots) {
                ItemStack s = inv.items.get(i);
                risk |= Loot.has(s, Loot.RISK);
                ItemStack rem = s.getCraftingRemainingItem();
                if (!rem.isEmpty()) remains.add(rem.copy());
                s.shrink(1);
            }
            ItemStack out = r.getResultItem(p.server.registryAccess()).copy();
            if (risk) Loot.mark(out, Loot.RISK, Loot.SAFE);
            out.onCraftedBy(p.level(), p, out.getCount());
            p.awardStat(Stats.ITEM_CRAFTED.get(out.getItem()), out.getCount());
            if (!inv.add(out)) p.drop(out, false);
            for (ItemStack rem : remains) if (!inv.add(rem)) p.drop(rem, false);
            made++;
        }
        if (made == 0) Fx.err(p, "FABRICAR", "Te faltan materiales.");
        else Fx.sound(p, net.minecraft.sounds.SoundEvents.UI_STONECUTTER_TAKE_RESULT, 0.6f, 1.2f);
        p.containerMenu.broadcastChanges();
    }
}
