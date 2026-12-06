package com.rodsquare.network.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The arm under the notebook stays up, still, whatever the legs do: it carries it, it does not swing. */
@Mixin(PlayerModel.class)
public class PlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void network$carry(LivingEntity e, float limb, float amount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!(e instanceof Player p) || !com.rodsquare.network.Laptop.holds(p)) return;
        PlayerModel<?> m = (PlayerModel<?>) (Object) this;
        m.leftArm.xRot = -0.87f; m.leftArm.yRot = 0.12f; m.leftArm.zRot = 0;
        m.leftSleeve.copyFrom(m.leftArm);
    }
}
