package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.erydon.block.ArchitecturalPartRaycast;
import com.oliver.erydon.block.OverhangingPartRaycast;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.CollisionGetter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Admit only families with actual occupied geometry in the engine's edge or corner cells. */
@Mixin(BlockCollisions.class)
abstract class SpiralStairCollisionIteratorMixin {
    @Shadow @Final private AABB box;
    @Shadow @Final private BlockPos.MutableBlockPos pos;
    @Shadow @Final private CollisionGetter collisionGetter;
    @Shadow private BlockGetter getChunk(int x, int z) { throw new AssertionError(); }

    @ModifyExpressionValue(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/Cursor3D;getNextType()I"))
    private int erydon$admitArchitecturalCorner(int axes, @Local(ordinal = 0) int x,
                                         @Local(ordinal = 1) int y, @Local(ordinal = 2) int z) {
        if (axes != 3 || !OverhangingPartRaycast.withinCornerHeight(y, box)) return axes;
        BlockGetter chunk;
        if (collisionGetter instanceof ServerLevel server) {
            if (!server.getServer().isSameThread()) return axes;
            // The vanilla iterator's getChunkAsView can wait even with create=false.
            chunk = server.getChunkSource().getChunkNow(x >> 4, z >> 4);
        } else {
            chunk = getChunk(x, z);
        }
        if (chunk == null || !ArchitecturalPartRaycast.mayCollideAtCorner(chunk.getBlockState(pos.set(x, y, z)))) return axes;
        // The existing two-axis test below then passes only this owner's real collision to vanilla.
        return 2;
    }

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/world/level/block/Block;)Z"))
    private boolean erydon$admitOverhangingPart(BlockState state, Block tested, Operation<Boolean> original) {
        return original.call(state, tested) || tested == Blocks.MOVING_PISTON
                && OverhangingPartRaycast.mayCollideDiagonally(state);
    }
}
