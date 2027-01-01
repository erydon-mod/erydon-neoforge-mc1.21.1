package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;

/** Single-cuboid vertical layers have one unambiguous mounting plane for every horizontal face. */
public final class WallLightSupport {
    private WallLightSupport() { }

    static boolean isLayer(Block block) {
        return block instanceof LayerVerticalBlock || block instanceof LayerVerticalTranslucentBlock
                || block instanceof LayerMultifaceBlock;
    }

    public static WallLightMount offset(BlockGetter world, BlockPos owner, BlockState light) {
        if (world == EmptyBlockGetter.INSTANCE) return WallLightMount.NONE;
        var facing = light.getValue(LightBlock.FACING);
        BlockPos supportPos = owner.relative(facing);
        BlockState support;
        if (world instanceof ServerLevel serverWorld) {
            // Lighting workers query dynamic shapes while their chunk is still
            // being prepared. A World#getBlockState read can await that same
            // chunk's lighting future and strand the integrated server.
            if (!serverWorld.getServer().isSameThread()) return WallLightMount.NONE;
            var chunk = serverWorld.getChunkSource().getChunkNow(
                    supportPos.getX() >> 4, supportPos.getZ() >> 4);
            if (chunk == null) return WallLightMount.NONE;
            support = chunk.getBlockState(supportPos);
        } else {
            // Client chunk snapshots and bounded BlockViews do not load chunks.
            support = world.getBlockState(supportPos);
        }
        Direction layerFacing = StackableLayer.singleVerticalFace(support);
        return layerFacing == null ? WallLightMount.NONE
                : WallLightMount.forLayer(facing, layerFacing, support.getValue(LayerVerticalBlock.LAYERS));
    }
}
