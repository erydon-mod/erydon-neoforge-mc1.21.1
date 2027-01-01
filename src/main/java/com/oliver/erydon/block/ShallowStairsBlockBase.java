package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public abstract class ShallowStairsBlockBase extends StairBlock implements SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final boolean SHARED_SHAPES_ENABLED =
            Boolean.parseBoolean(System.getProperty("erydon.perf.shared_stair_shapes", "true"));
    // The per-material cache is only needed by the performance comparison mode.
    private final Map<BlockState, VoxelShape> localShapes = SHARED_SHAPES_ENABLED ? null : new ConcurrentHashMap<>();

    public ShallowStairsBlockBase(BlockState baseBlockState, Properties settings) {
        super(baseBlockState, settings);
    }

    // HALF must be inert for geometry. Subclasses override if needed.
    protected boolean isTopHalf() { return false; }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (SHARED_SHAPES_ENABLED) return ShallowStairShapes.get(isTopHalf(), state.getValue(FACING), state.getValue(SHAPE));
        return localShapes.computeIfAbsent(state.setValue(HALF, defaultBlockState().getValue(HALF)).setValue(WATERLOGGED, false),
                key -> ShallowStairShapes.create(isTopHalf(), key.getValue(FACING), key.getValue(SHAPE)));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockGetter world = ctx.getLevel();
        // The item fixes the height of this section, regardless of where the player clicks.
        BlockState state = defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection())
                .setValue(WATERLOGGED, world.getFluidState(pos).getType() == Fluids.WATER);
        return state.setValue(SHAPE, cornerShape(state, world, pos));
    }

    @Override
    public BlockState updateShape(BlockState state,
                                                Direction direction,
                                                BlockState neighborState,
                                                LevelAccessor world,
                                                BlockPos pos,
                                                BlockPos neighborPos) {
        if (!direction.getAxis().isHorizontal()) {
            return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
        }
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        return state.setValue(SHAPE, cornerShape(state, world, pos));
    }

    private StairsShape cornerShape(BlockState state, BlockGetter world, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockState front = world.getBlockState(pos.relative(facing));
        if (isMatchingStairSection(front)) {
            Direction turn = front.getValue(FACING);
            if (turn.getAxis() != facing.getAxis()
                    && !continuesStraight(world, pos.relative(turn.getOpposite()), facing)) {
                return turn == facing.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
            }
        }

        BlockState back = world.getBlockState(pos.relative(facing.getOpposite()));
        if (isMatchingStairSection(back)) {
            Direction turn = back.getValue(FACING);
            if (turn.getAxis() != facing.getAxis() && !continuesStraight(world, pos.relative(turn), facing)) {
                return turn == facing.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
            }
        }
        return StairsShape.STRAIGHT;
    }

    private boolean continuesStraight(BlockGetter world, BlockPos pos, Direction facing) {
        BlockState state = world.getBlockState(pos);
        return isMatchingStairSection(state) && state.getValue(FACING) == facing;
    }

    private boolean isMatchingStairSection(BlockState state) {
        // Saved HALF can disagree with the fixed shallow geometry after a builder-tool flip.
        if (state.getBlock() instanceof ShallowStairsBlockBase shallow) {
            return shallow.isTopHalf() == isTopHalf();
        }
        return StairBlock.isStairs(state) && state.getValue(HALF) == defaultBlockState().getValue(HALF);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        // Both horizontal reflections reverse handedness, even if the facing stays the same.
        StairsShape shape = switch (state.getValue(SHAPE)) {
            case INNER_LEFT -> StairsShape.INNER_RIGHT;
            case INNER_RIGHT -> StairsShape.INNER_LEFT;
            case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
            case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
            case STRAIGHT -> StairsShape.STRAIGHT;
        };
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(SHAPE, shape);
    }
}
