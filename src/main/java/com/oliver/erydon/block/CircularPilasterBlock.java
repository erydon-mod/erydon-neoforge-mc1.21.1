package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

public class CircularPilasterBlock extends ColumnBlock {
    /** Outward normal of the curved front, independent of the two trim orientations. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public CircularPilasterBlock(Properties settings) {
        super(settings);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    protected boolean stacksWith(BlockState anchor, BlockState candidate) {
        return candidate.is(this) && candidate.getValue(FACING) == anchor.getValue(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockState below = ctx.getLevel().getBlockState(pos.below());
        BlockState above = ctx.getLevel().getBlockState(pos.above());
        Direction front = ctx.getClickedFace();
        boolean fromAbove = front == Direction.DOWN;
        if (front.getAxis() == Direction.Axis.Y) {
            BlockState source = fromAbove ? above : below;
            if (!source.is(this)) source = fromAbove ? below : above;
            front = source.is(this) ? source.getValue(FACING) : ctx.getHorizontalDirection().getOpposite();
        }
        return placementBetween(defaultBlockState().setValue(FACING, front), below, above, fromAbove);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    // Use the same virtual authoredShape hook as outline, collision and part raycast.
    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return authoredShape(state);
    }
}
