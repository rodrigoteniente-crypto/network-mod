package com.rodsquare.network.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stickers go on wherever the game draws a thing: in the hand, on the ground, in a slot, on someone else. */
@Mixin(ItemRenderer.class)
public class ItemRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void network$icon(ItemStack st, ItemDisplayContext ctx, boolean left, PoseStack ps, MultiBufferSource buf, int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (!st.isEmpty() && com.rodsquare.network.StickerFx.icon(st, ctx, left, ps, buf, light, model)) ci.cancel();
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
    private void network$stickers(ItemStack st, ItemDisplayContext ctx, boolean left, PoseStack ps, MultiBufferSource buf, int light, int overlay, BakedModel model, CallbackInfo ci) {
        com.rodsquare.network.StickerFx.item(st, ctx, ps, buf, light, model);
    }
}
