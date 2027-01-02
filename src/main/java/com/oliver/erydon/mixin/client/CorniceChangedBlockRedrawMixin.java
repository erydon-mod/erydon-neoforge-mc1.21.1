package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.client.CorniceClientRedraw;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Changed owner/support packets must invalidate peers after the new scene data is actually stored. */
@Mixin(Level.class)
public abstract class CorniceChangedBlockRedrawMixin {
    // NeoForge moves the notification out of setBlock so deferred changes also pass through this hook.
    @WrapOperation(method = "markAndNotifyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;II)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;onBlockStateChange(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void erydon$redrawAppliedCorniceChange(Level world, BlockPos pos, BlockState oldState, BlockState newState,
                                                  Operation<Void> original) {
        original.call(world, pos, oldState, newState);
        CorniceClientRedraw.afterChange(world, pos, oldState, newState);
    }
}
