package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.block.WindowArchBlock;
import com.oliver.erydon.block.CopingBlock;
import com.oliver.erydon.block.CorniceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep vanilla debris without multiplying it by fine architectural collision detail. */
@Mixin(ParticleEngine.class)
public abstract class WindowArchBreakParticlesMixin {
    @WrapOperation(method = "destroy", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape erydon$boundedArchWindowDebris(BlockState state, BlockGetter world, BlockPos pos,
                                                    Operation<VoxelShape> original) {
        if (state.getBlock() instanceof WindowArchBlock window) {
            return window.getBreakParticleShape(state);
        }
        if (state.getBlock() instanceof CopingBlock coping) {
            return coping.getBreakParticleShape(state);
        }
        if (state.getBlock() instanceof CorniceBlock cornice) {
            return cornice.getBreakParticleShape(state);
        }
        return original.call(state, world, pos);
    }
}
