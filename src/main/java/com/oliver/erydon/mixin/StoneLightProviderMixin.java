package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.erydon.block.StoneLightOcclusion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LightEngine.class)
abstract class StoneLightProviderMixin {
    @ModifyReturnValue(method = "hasDifferentLightProperties", at = @At("RETURN"))
    private static boolean erydon$checkChangedFaces(boolean original, BlockGetter world, BlockPos pos,
                                                    BlockState previous, BlockState next) {
        return original || (previous != next
                && StoneLightOcclusion.blockedFaces(previous) != StoneLightOcclusion.blockedFaces(next));
    }

    @ModifyReturnValue(method = "isEmptyShape", at = @At("RETURN"))
    private static boolean erydon$keepDirectionalState(boolean trivial, BlockState state) {
        return trivial && !StoneLightOcclusion.canOcclude(state);
    }

    @Inject(method = "getOcclusionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private static void erydon$directionalShape(BlockGetter world, BlockPos pos, BlockState state,
                                                Direction face, CallbackInfoReturnable<VoxelShape> result) {
        if (StoneLightOcclusion.blocksFace(state, face)) {
            result.setReturnValue(Shapes.block());
        }
    }

    @Inject(method = "getLightBlockInto", at = @At("HEAD"), cancellable = true)
    private static void erydon$directionalOpacity(BlockGetter world, BlockState fromState, BlockPos fromPos,
                                                  BlockState toState, BlockPos toPos, Direction direction,
                                                  int opacity, CallbackInfoReturnable<Integer> result) {
        if (StoneLightOcclusion.blocksPassage(fromState, toState, direction)) {
            result.setReturnValue(16);
        }
    }
}
