package com.rodsquare.network.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Server: Immersive Paintings edits (picture, frame, depth) only on your own lot and only with your own uploads. */
@Pseudo
@Mixin(targets = "net.conczin.immersive_paintings.network.payload.c2s.PaintingEditPayload")
public class PaintEditMixin {
    @Inject(method = "lambda$handle$1(Lnet/minecraft/world/entity/player/Player;ILjava/util/Map;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void network$own(Player p, int id, java.util.Map<?, ?> opts, CallbackInfo ci) {
        if (com.rodsquare.network.Paintings.refuse(p, id, opts)) ci.cancel();
    }
}
