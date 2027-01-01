package com.oliver.erydon.mixin.client;

import com.oliver.erydon.block.ShallowSlopeBlock;
import com.oliver.erydon.block.SlopeBlock;
import com.oliver.erydon.block.SlopeSteepBlock;
import com.oliver.erydon.block.SlopeVerticalBlock;
import com.oliver.erydon.block.SlopeVerticalLayerBlock;
import com.oliver.erydon.block.SlopeVerticalShallowBroadBlock;
import com.oliver.erydon.block.SlopeVerticalShallowNarrowBlock;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.LiquidBlockRenderer;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LiquidBlockRenderer.class)
abstract class FluidRendererMixin {

    @Shadow
    private float calculateAverageHeight(
            BlockAndTintGetter world,
            Fluid fluid,
            float currentHeight,
            float horizontalHeightA,
            float horizontalHeightB,
            BlockPos diagonalPos
    ) {
        throw new AssertionError();
    }

    @Redirect(
            method = "tesselate",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/block/LiquidBlockRenderer;calculateAverageHeight(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;FFFLnet/minecraft/core/BlockPos;)F",
                    ordinal = 0
            )
    )
    private float erydon$flattenNorthEastCorner(
            LiquidBlockRenderer instance,
            BlockAndTintGetter world,
            Fluid fluid,
            float currentHeight,
            float horizontalHeightA,
            float horizontalHeightB,
            BlockPos diagonalPos,
            BlockAndTintGetter renderView,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState
    ) {
        return this.erydon$getSlopeHeightOrVanilla(world, fluid, currentHeight, horizontalHeightA, horizontalHeightB, diagonalPos, blockState, fluidState);
    }

    @Redirect(
            method = "tesselate",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/block/LiquidBlockRenderer;calculateAverageHeight(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;FFFLnet/minecraft/core/BlockPos;)F",
                    ordinal = 1
            )
    )
    private float erydon$flattenNorthWestCorner(
            LiquidBlockRenderer instance,
            BlockAndTintGetter world,
            Fluid fluid,
            float currentHeight,
            float horizontalHeightA,
            float horizontalHeightB,
            BlockPos diagonalPos,
            BlockAndTintGetter renderView,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState
    ) {
        return this.erydon$getSlopeHeightOrVanilla(world, fluid, currentHeight, horizontalHeightA, horizontalHeightB, diagonalPos, blockState, fluidState);
    }

    @Redirect(
            method = "tesselate",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/block/LiquidBlockRenderer;calculateAverageHeight(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;FFFLnet/minecraft/core/BlockPos;)F",
                    ordinal = 2
            )
    )
    private float erydon$flattenSouthEastCorner(
            LiquidBlockRenderer instance,
            BlockAndTintGetter world,
            Fluid fluid,
            float currentHeight,
            float horizontalHeightA,
            float horizontalHeightB,
            BlockPos diagonalPos,
            BlockAndTintGetter renderView,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState
    ) {
        return this.erydon$getSlopeHeightOrVanilla(world, fluid, currentHeight, horizontalHeightA, horizontalHeightB, diagonalPos, blockState, fluidState);
    }

    @Redirect(
            method = "tesselate",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/block/LiquidBlockRenderer;calculateAverageHeight(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;FFFLnet/minecraft/core/BlockPos;)F",
                    ordinal = 3
            )
    )
    private float erydon$flattenSouthWestCorner(
            LiquidBlockRenderer instance,
            BlockAndTintGetter world,
            Fluid fluid,
            float currentHeight,
            float horizontalHeightA,
            float horizontalHeightB,
            BlockPos diagonalPos,
            BlockAndTintGetter renderView,
            BlockPos pos,
            VertexConsumer vertexConsumer,
            BlockState blockState,
            FluidState fluidState
    ) {
        return this.erydon$getSlopeHeightOrVanilla(world, fluid, currentHeight, horizontalHeightA, horizontalHeightB, diagonalPos, blockState, fluidState);
    }

    private float erydon$getSlopeHeightOrVanilla(
            BlockAndTintGetter world,
            Fluid fluid,
            float currentHeight,
            float horizontalHeightA,
            float horizontalHeightB,
            BlockPos diagonalPos,
            BlockState blockState,
            FluidState fluidState
    ) {
        if (fluid == Fluids.WATER && this.erydon$isSlopeWaterSurface(blockState, fluidState)) {
            return fluidState.getOwnHeight();
        }

        return this.calculateAverageHeight(world, fluid, currentHeight, horizontalHeightA, horizontalHeightB, diagonalPos);
    }

    private boolean erydon$isSlopeWaterSurface(BlockState blockState, FluidState fluidState) {
        if (fluidState.getType() != Fluids.WATER) {
            return false;
        }

        return blockState.getBlock() instanceof SlopeBlock
                || blockState.getBlock() instanceof ShallowSlopeBlock
                || blockState.getBlock() instanceof SlopeSteepBlock
                || blockState.getBlock() instanceof SlopeVerticalBlock
                || blockState.getBlock() instanceof SlopeVerticalLayerBlock
                || blockState.getBlock() instanceof SlopeVerticalShallowBroadBlock
                || blockState.getBlock() instanceof SlopeVerticalShallowNarrowBlock;
    }
}
