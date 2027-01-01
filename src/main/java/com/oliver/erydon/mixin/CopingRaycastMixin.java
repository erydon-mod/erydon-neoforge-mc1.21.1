package com.oliver.erydon.mixin;

import com.oliver.erydon.block.CopingRaycast;
import com.oliver.erydon.block.CorniceRaycast;
import com.oliver.erydon.block.LoadedInteractionView;
import com.oliver.erydon.block.OverhangingPartRaycast;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.ClipContext;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockGetter.class)
public interface CopingRaycastMixin {
    @ModifyReturnValue(method="clipWithInteractionOverride",at=@At("RETURN"))
    default BlockHitResult erydon$targetCoping(BlockHitResult original,Vec3 start,Vec3 end,BlockPos pos,VoxelShape shape,BlockState state) {
        BlockGetter view = LoadedInteractionView.of((BlockGetter)this);
        if (view == net.minecraft.world.level.EmptyBlockGetter.INSTANCE) return original;
        BlockHitResult cap = CopingRaycast.closest(view,start,end,pos,state,original);
        return CorniceRaycast.closest(view,start,end,pos,state,cap);
    }
    @WrapOperation(method = "lambda$clip$2", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockGetter;clipWithInteractionOverride(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/phys/BlockHitResult;"))
    default BlockHitResult erydon$targetOverhangingParts(BlockGetter view, Vec3 start, Vec3 end, BlockPos cell,
            VoxelShape shape, BlockState state, Operation<BlockHitResult> original, @Local(argsOnly = true) ClipContext context) {
        BlockHitResult hit = original.call(view, start, end, cell, shape, state);
        if (shape == Shapes.block() && hit != null && hit.getBlockPos().equals(cell)) return hit;
        return OverhangingPartRaycast.closest(view, context, cell, state, hit);
    }
}
