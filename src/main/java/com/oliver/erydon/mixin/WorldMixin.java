package com.oliver.erydon.mixin;

import com.oliver.erydon.block.DiagonalWallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class WorldMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void erydon$refreshGeorgianWallDiagonalConnections(BlockPos pos,
                                                               BlockState state,
                                                               int flags,
                                                               int maxUpdateDepth,
                                                               CallbackInfoReturnable<Boolean> cir) {
        Level world = (Level) (Object) this;
        if (cir.getReturnValueZ()) {
            DiagonalWallBlock.refreshAroundChangedBlock(world, pos);
        }
    }
}
