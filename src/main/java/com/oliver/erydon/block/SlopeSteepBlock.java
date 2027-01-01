package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;

public class SlopeSteepBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends SlopeSteepBlock> codec() {
        return simpleCodec(settings -> new SlopeSteepBlock(settings, variant));
    }


    public enum Variant {
        LOWER,
        UPPER
    }

    public enum SlopeShape implements StringRepresentable {
        STRAIGHT("straight"),
        INNER_LEFT("inner_left"),
        INNER_RIGHT("inner_right"),
        OUTER_LEFT("outer_left"),
        OUTER_RIGHT("outer_right");

        private final String name;

        SlopeShape(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<SlopeShape> SHAPE = EnumProperty.create("shape", SlopeShape.class);
    public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    // Base orientation: facing=EAST with y=0 is treated as native.
    private static final VoxelShape LOWER_STRAIGHT = buildLowerStraight();
    private static final VoxelShape LOWER_INNER = buildLowerInner();
    private static final VoxelShape LOWER_OUTER = buildLowerOuter();
    private static final VoxelShape UPPER_STRAIGHT = buildUpperStraight();
    private static final VoxelShape UPPER_INNER = buildUpperInner();
    private static final VoxelShape UPPER_OUTER = buildUpperOuter();

    private static final Direction[] HORIZONTALS = new Direction[]{
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private static final VoxelShape[][] LOWER_BOTTOM_CACHE = buildVoxelCache(Variant.LOWER, Half.BOTTOM);
    private static final VoxelShape[][] LOWER_TOP_CACHE = buildVoxelCache(Variant.LOWER, Half.TOP);
    private static final VoxelShape[][] UPPER_BOTTOM_CACHE = buildVoxelCache(Variant.UPPER, Half.BOTTOM);
    private static final VoxelShape[][] UPPER_TOP_CACHE = buildVoxelCache(Variant.UPPER, Half.TOP);

    private final Variant variant;

    public Variant variant() { return variant; }

    public SlopeSteepBlock(Properties settings, Variant variant) {
        super(settings);
        this.variant = variant;
        this.registerDefaultState(
                this.stateDefinition.any()
                        .setValue(FACING, Direction.NORTH)
                        .setValue(SHAPE, SlopeShape.STRAIGHT)
                        .setValue(HALF, Half.BOTTOM)
                        .setValue(WATERLOGGED, false)
        );
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE, HALF, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        boolean waterlogged = ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER;

        Half half;
        if (ctx.getClickedFace() == Direction.DOWN) {
            half = Half.TOP;
        } else if (ctx.getClickedFace() == Direction.UP) {
            half = Half.BOTTOM;
        } else {
            double hitY = ctx.getClickLocation().y - ctx.getClickedPos().getY();
            half = (hitY > 0.5) ? Half.TOP : Half.BOTTOM;
        }

        BlockState placed = this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(HALF, half)
                .setValue(WATERLOGGED, waterlogged)
                .setValue(SHAPE, SlopeShape.STRAIGHT);

        return getStateWithShape(placed, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState state,
                                                Direction direction,
                                                BlockState neighborState,
                                                LevelAccessor world,
                                                BlockPos pos,
                                                BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        if (direction.getAxis().isHorizontal()) {
            return getStateWithShape(state, world, pos);
        }
        return state;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getVoxelForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getVoxelForState(state);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    public boolean canPlaceLiquid(net.minecraft.world.entity.player.Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        return !state.getValue(WATERLOGGED) && fluid == Fluids.WATER;
    }

    @Override
    public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluidState) {
        if (!state.getValue(WATERLOGGED) && fluidState.getType() == Fluids.WATER) {
            world.setBlock(pos, state.setValue(WATERLOGGED, true), Block.UPDATE_ALL);
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
            return true;
        }
        return false;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction facing = state.getValue(FACING);
        SlopeShape shape = state.getValue(SHAPE);

        if (mirror == Mirror.NONE) {
            return state;
        }
        // A reflection reverses every corner's hand, even when its facing is unchanged.
        return state.setValue(FACING, mirror.mirror(facing)).setValue(SHAPE, swapLeftRight(shape));
    }

    private static SlopeShape swapLeftRight(SlopeShape shape) {
        return switch (shape) {
            case INNER_LEFT -> SlopeShape.INNER_RIGHT;
            case INNER_RIGHT -> SlopeShape.INNER_LEFT;
            case OUTER_LEFT -> SlopeShape.OUTER_RIGHT;
            case OUTER_RIGHT -> SlopeShape.OUTER_LEFT;
            default -> shape;
        };
    }


    private VoxelShape getVoxelForState(BlockState state) {
        Direction facing = state.getValue(FACING);
        SlopeShape shape = state.getValue(SHAPE);
        Half half = state.getValue(HALF);

        VoxelShape[][] cache;
        if (variant == Variant.UPPER) {
            cache = (half == Half.TOP) ? UPPER_TOP_CACHE : UPPER_BOTTOM_CACHE;
        } else {
            cache = (half == Half.TOP) ? LOWER_TOP_CACHE : LOWER_BOTTOM_CACHE;
        }

        return cache[shape.ordinal()][horizontalIndex(facing)];
    }

    private BlockState getStateWithShape(BlockState state, BlockGetter world, BlockPos pos) {
        SlopeShape computed = computeCornerShape(state, world, pos);
        return state.setValue(SHAPE, computed);
    }

    private SlopeShape computeCornerShape(BlockState state, BlockGetter world, BlockPos pos) {
        Direction facing = state.getValue(FACING);

        BlockState front = world.getBlockState(pos.relative(facing));
        if (isSameVariantSlope(front, state)) {
            Direction frontFacing = front.getValue(FACING);
            if (frontFacing.getAxis() != facing.getAxis()
                    && isDifferentOrientation(state, world, pos, frontFacing.getOpposite())) {
                return (frontFacing == facing.getCounterClockWise())
                        ? SlopeShape.INNER_LEFT
                        : SlopeShape.INNER_RIGHT;
            }
        }

        BlockState back = world.getBlockState(pos.relative(facing.getOpposite()));
        if (isSameVariantSlope(back, state)) {
            Direction backFacing = back.getValue(FACING);
            if (backFacing.getAxis() != facing.getAxis()
                    && isDifferentOrientation(state, world, pos, backFacing)) {
                return (backFacing == facing.getCounterClockWise())
                        ? SlopeShape.OUTER_LEFT
                        : SlopeShape.OUTER_RIGHT;
            }
        }

        return SlopeShape.STRAIGHT;
    }

    private boolean isDifferentOrientation(BlockState state, BlockGetter world, BlockPos pos, Direction dir) {
        BlockState other = world.getBlockState(pos.relative(dir));
        return !(isSameVariantSlope(other, state) && other.getValue(FACING) == state.getValue(FACING));
    }

    private boolean isSameVariantSlope(BlockState otherState, BlockState selfState) {
        if (!(otherState.getBlock() instanceof SlopeSteepBlock other)) {
            return false;
        }
        if (other.variant != this.variant) {
            return false;
        }
        return otherState.getValue(HALF) == selfState.getValue(HALF);
    }

    private static VoxelShape[][] buildVoxelCache(Variant variant, Half half) {
        boolean upper = variant == Variant.UPPER;

        VoxelShape straight = upper ? UPPER_STRAIGHT : LOWER_STRAIGHT;
        VoxelShape inner = upper ? UPPER_INNER : LOWER_INNER;
        VoxelShape outer = upper ? UPPER_OUTER : LOWER_OUTER;

        if (half == Half.TOP) {
            straight = SlopeGrid.flipForTop(straight);
            inner = SlopeGrid.flipForTop(inner);
            outer = SlopeGrid.flipForTop(outer);
        }

        VoxelShape[][] cache = new VoxelShape[SlopeShape.values().length][4];

        for (SlopeShape shape : SlopeShape.values()) {
            VoxelShape base = switch (shape) {
                case INNER_LEFT, INNER_RIGHT -> inner;
                case OUTER_LEFT, OUTER_RIGHT -> outer;
                case STRAIGHT -> straight;
            };

            for (Direction facing : HORIZONTALS) {
                int steps = Math.floorMod(modelYRotation(facing,shape,half),360)/90;

                cache[shape.ordinal()][horizontalIndex(facing)] = SlopeGrid.rotateClockwise(base, steps);
            }
        }

        return cache;
    }

    private static VoxelShape buildLowerStraight() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0, 0.03125, 1, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0625, 0.0625, 0, 0.09375, 0.875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.03125, 0.0625, 0, 0.0625, 0.9375, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.09375, 0.0625, 0, 0.125, 0.8125, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.125, 0.0625, 0, 0.15625, 0.75, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.15625, 0.0625, 0, 0.1875, 0.6875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.1875, 0.0625, 0, 0.21875, 0.625, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.21875, 0.0625, 0, 0.25, 0.5625, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.25, 0.0625, 0, 0.28125, 0.5, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.28125, 0.0625, 0, 0.3125, 0.4375, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.3125, 0.0625, 0, 0.34375, 0.375, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.34375, 0.0625, 0, 0.375, 0.3125, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.375, 0.0625, 0, 0.40625, 0.25, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.40625, 0.0625, 0, 0.4375, 0.1875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.4375, 0.0625, 0, 0.46875, 0.125, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 0.5, 0.0625, 1), BooleanOp.OR);

        return shape;
    }

    private static VoxelShape buildLowerInner() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0006250000000000006, 0, 0.5, 0.063125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.4375, 0.063125, 0, 0.46875, 0.125625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.40625, 0.06312499999999999, 0, 0.4375, 0.188125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.375, 0.06312499999999999, 0, 0.40625, 0.250625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.34375, 0.06312499999999999, 0, 0.375, 0.313125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.3125, 0.06312499999999999, 0, 0.34375, 0.375625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.28125, 0.06312499999999999, 0, 0.3125, 0.438125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.25, 0.06312499999999999, 0, 0.28125, 0.500625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.21875, 0.06312499999999999, 0, 0.25, 0.563125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.1875, 0.06312499999999999, 0, 0.21875, 0.625625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.15625, 0.06312499999999999, 0, 0.1875, 0.688125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.125, 0.06312499999999999, 0, 0.15625, 0.750625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.09375, 0.06312499999999999, 0, 0.125, 0.813125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.03125, 0.06312499999999999, 0, 0.0625, 0.938125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0625, 0.06312499999999999, 0, 0.09375, 0.875625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.06312499999999999, 0, 0.03125, 0.999375, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.96875, 0.999375, 1, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.90625, 1, 0.875, 0.9375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.9375, 1, 0.9375, 0.96875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.875, 1, 0.8125, 0.90625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.84375, 1, 0.75, 0.875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.8125, 1, 0.6875, 0.84375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.78125, 1, 0.625, 0.8125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.75, 1, 0.5625, 0.78125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.71875, 1, 0.5, 0.75), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.6875, 1, 0.4375, 0.71875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.65625, 1, 0.375, 0.6875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.625, 1, 0.3125, 0.65625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.59375, 1, 0.25, 0.625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.5625, 1, 0.1875, 0.59375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0.53125, 1, 0.125, 0.5625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0.5, 1, 0.0625, 1), BooleanOp.OR);

        return shape;
    }

    private static VoxelShape buildLowerOuter() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.9375, 0.9687499737739563, 0.031875014305114746, 1, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.0625, 0.5312499737739563, 0.46937501430511475, 0.125, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0, 0.49999997377395633, 0.5006250143051147, 0.0625, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.125, 0.5624999737739563, 0.43812501430511475, 0.1875, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.1875, 0.5937499737739563, 0.40687501430511475, 0.25, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.25, 0.6249999737739563, 0.37562501430511475, 0.3125, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.3125, 0.6562499737739563, 0.34437501430511475, 0.375, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.375, 0.6874999737739563, 0.31312501430511475, 0.4375, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.4375, 0.7187499737739563, 0.28187501430511475, 0.5, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.5, 0.7499999737739563, 0.25062501430511475, 0.5625, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.5625, 0.7812499737739563, 0.21937501430511475, 0.625, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.625, 0.8124999737739563, 0.18812501430511475, 0.6875, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.6875, 0.8437499737739563, 0.15687501430511475, 0.75, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.75, 0.8749999737739563, 0.12562501430511475, 0.8125, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.875, 0.9374999737739563, 0.06312501430511475, 0.9375, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.8125, 0.9062499737739563, 0.09437501430511475, 0.875, 0.9999999737739563), BooleanOp.OR);

        return shape;
    }

    private static VoxelShape buildUpperStraight() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.0625, 0, 0.53125, 1, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.5625, 0.0625, 0, 0.59375, 0.875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.53125, 0.0625, 0, 0.5625, 0.9375, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.59375, 0.0625, 0, 0.625, 0.8125, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.625, 0.0625, 0, 0.65625, 0.75, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.65625, 0.0625, 0, 0.6875, 0.6875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.6875, 0.0625, 0, 0.71875, 0.625, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.71875, 0.0625, 0, 0.75, 0.5625, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.75, 0.0625, 0, 0.78125, 0.5, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.78125, 0.0625, 0, 0.8125, 0.4375, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.8125, 0.0625, 0, 0.84375, 0.375, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.84375, 0.0625, 0, 0.875, 0.3125, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.875, 0.0625, 0, 0.90625, 0.25, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.90625, 0.0625, 0, 0.9375, 0.1875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.9375, 0.0625, 0, 0.96875, 0.125, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 1, 0.0625, 1), BooleanOp.OR);

        return shape;
    }

    private static VoxelShape buildUpperInner() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.9375, 0.063125, 0, 0.96875, 0.125625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.90625, 0.06312499999999999, 0, 0.9375, 0.188125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.875, 0.06312499999999999, 0, 0.90625, 0.250625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.84375, 0.06312499999999999, 0, 0.875, 0.313125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.8125, 0.06312499999999999, 0, 0.84375, 0.375625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.78125, 0.06312499999999999, 0, 0.8125, 0.438125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.75, 0.06312499999999999, 0, 0.78125, 0.500625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.71875, 0.06312499999999999, 0, 0.75, 0.563125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.6875, 0.06312499999999999, 0, 0.71875, 0.625625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.65625, 0.06312499999999999, 0, 0.6875, 0.688125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.625, 0.06312499999999999, 0, 0.65625, 0.750625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.59375, 0.06312499999999999, 0, 0.625, 0.813125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.53125, 0.06312499999999999, 0, 0.5625, 0.938125, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.5625, 0.06312499999999999, 0, 0.59375, 0.875625, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.06312499999999999, 0, 0.53125, 0.999375, 0.999375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.46875, 0.999375, 1, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.40625, 0.999375, 0.875, 0.4375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.4375, 0.999375, 0.9375, 0.46875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.375, 0.999375, 0.8125, 0.40625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.34375, 0.999375, 0.75, 0.375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.3125, 0.999375, 0.6875, 0.34375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.28125, 0.999375, 0.625, 0.3125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.25, 0.999375, 0.5625, 0.28125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.21875, 0.999375, 0.5, 0.25), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.1875, 0.999375, 0.4375, 0.21875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.15625, 0.999375, 0.375, 0.1875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.125, 0.999375, 0.3125, 0.15625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.09375, 0.999375, 0.25, 0.125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.0625, 0.999375, 0.1875, 0.09375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0.0625, 0.03125, 0.999375, 0.125, 0.0625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.000625, 0, 0.000625, 0.999375, 0.0625, 1.000625), BooleanOp.OR);

        return shape;
    }

    private static VoxelShape buildUpperOuter() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.9375, 0.46874997377395633, 0.5318750143051147, 1, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0, -2.622604367008563e-8, 1.0006250143051147, 0.0625, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.0625, 0.03124997377395633, 0.9693750143051147, 0.125, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.125, 0.06249997377395633, 0.9381250143051147, 0.1875, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.1875, 0.09374997377395633, 0.9068750143051147, 0.25, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.25, 0.12499997377395633, 0.8756250143051147, 0.3125, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.3125, 0.15624997377395633, 0.8443750143051147, 0.375, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.375, 0.18749997377395633, 0.8131250143051147, 0.4375, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.4375, 0.21874997377395633, 0.7818750143051147, 0.5, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.5, 0.24999997377395633, 0.7506250143051147, 0.5625, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.5625, 0.28124997377395633, 0.7193750143051147, 0.625, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.625, 0.31249997377395633, 0.6881250143051147, 0.6875, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.6875, 0.34374997377395633, 0.6568750143051147, 0.75, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.75, 0.37499997377395633, 0.6256250143051147, 0.8125, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.875, 0.43749997377395633, 0.5631250143051147, 0.9375, 0.9999999737739563), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0006250143051147461, 0.8125, 0.40624997377395633, 0.5943750143051147, 0.875, 0.9999999737739563), BooleanOp.OR);

        return shape;
    }

    private static int yStepsForFacing(Direction facing) {
        return switch (facing) {
            case EAST -> 0;
            case SOUTH -> 1;
            case WEST -> 2;
            case NORTH -> 3;
            default -> 0;
        };
    }

    public static int modelYRotation(Direction facing,SlopeShape shape,Half half) {
        return SlopeOrientation.steep(facing,half,shape);
    }

    private static int horizontalIndex(Direction d) {
        return switch (d) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }
}
