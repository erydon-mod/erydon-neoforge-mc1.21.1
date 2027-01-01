package com.oliver.erydon.block;

import com.oliver.erydon.ErydonConfig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

public final class BrazierBlock extends Block implements ConfigurableLuminance {

    private static final FireVesselShapes SHAPES = FireVesselShapes.load("brazier");
    private static final VoxelShape CULLING = Block.box(.5, 0, .5, 15.5, 18.5, 15.5);

    public BrazierBlock(Properties settings) {
        super(settings);
    }

    public static int luminance(BlockState state) {
        return ErydonConfig.brazierLightLevel();
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES.outline();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES.body();
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return CULLING;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }
}
