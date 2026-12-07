package com.rodsquare.network.mixin;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nobody wears a cape here (and an elytra shows the plain one, not a cape's): everybody's skin comes without it. */
@Mixin(AbstractClientPlayer.class)
public class NoCapeMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void network$noCape(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin s = cir.getReturnValue();
        if (s != null && (s.capeTexture() != null || s.elytraTexture() != null))
            cir.setReturnValue(new PlayerSkin(s.texture(), s.textureUrl(), null, null, s.model(), s.secure()));
    }
}
