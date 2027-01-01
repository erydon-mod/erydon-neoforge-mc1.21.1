package com.oliver.erydon.mixin.compat.starlight;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.block.StoneLightOcclusion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "ca.spottedleaf.starlight.common.light.StarLightEngine", remap = false)
abstract class StoneLightEngineMixin {
    @WrapOperation(method = {"performLightIncrease", "performLightDecrease"}, require = 6,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getFaceOcclusionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape erydon$directionalShape(BlockState state, BlockGetter world, BlockPos pos,
                                                Direction face, Operation<VoxelShape> original) {
        return StoneLightOcclusion.blocksFace(state, face) ? Shapes.block()
                : original.call(state, world, pos, face);
    }
}
