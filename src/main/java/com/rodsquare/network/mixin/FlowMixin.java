package com.rodsquare.network.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In the city a fluid does not run out of the lot it was poured on (lava's own version turns to stone before the plain one runs: both). */
@Mixin({FlowingFluid.class, LavaFluid.class})
public class FlowMixin {
    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
    private void network$stay(LevelAccessor level, BlockPos pos, BlockState state, Direction dir, FluidState fluid, CallbackInfo ci) {
        if (!com.rodsquare.network.Plots.flows(level, pos.relative(dir.getOpposite()), pos)) ci.cancel();
    }
}
