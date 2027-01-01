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

public class ShallowSlopeBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends ShallowSlopeBlock> codec() {
        return simpleCodec(settings -> new ShallowSlopeBlock(settings, variant));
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

    // Use 1/32 increments to match your Blockbench voxel dumps (0.03125 steps).
    private static final int STEPS = 32;

    // --- Procedural voxel shapes (collision/outline) ---
    // Base orientation matches your current blockstate pattern:
    // facing=EAST with y=0 is treated as "native".
    // The wedge is LOW on the EAST edge (x=1) and rises toward WEST (x=0).
    private static final VoxelShape LOWER_STRAIGHT = createSteppedSlopeX(0.0, 0.5); // 0.0 -> 0.5
    private static final VoxelShape UPPER_STRAIGHT = createSteppedSlopeX(0.5, 0.5); // 0.5 -> 1.0 (still solid below)

    // Inner/outer are derived from the straight slope by combining with a 90° CCW rotated copy.
    private static final VoxelShape LOWER_INNER = createInnerFromStraight(LOWER_STRAIGHT);
    private static final VoxelShape LOWER_OUTER = createOuterFromStraight(LOWER_STRAIGHT);
    private static final VoxelShape UPPER_INNER = createInnerFromStraight(UPPER_STRAIGHT);
    private static final VoxelShape UPPER_OUTER = createOuterFromStraight(UPPER_STRAIGHT);

    // Horizontal directions in index order matching horizontalIndex()
    private static final Direction[] HORIZONTALS = new Direction[]{
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    // Cache rotated voxel shapes for (shape x facing) so we don't rebuild per-call.
    private static final VoxelShape[][] LOWER_BOTTOM_CACHE = buildVoxelCache(Variant.LOWER, Half.BOTTOM);
    private static final VoxelShape[][] LOWER_TOP_CACHE = buildVoxelCache(Variant.LOWER, Half.TOP);
    private static final VoxelShape[][] UPPER_BOTTOM_CACHE = buildVoxelCache(Variant.UPPER, Half.BOTTOM);
    private static final VoxelShape[][] UPPER_TOP_CACHE = buildVoxelCache(Variant.UPPER, Half.TOP);

    private static VoxelShape[][] buildVoxelCache(Variant variant, Half half) {
        boolean upper = variant == Variant.UPPER;

        VoxelShape straight = upper ? UPPER_STRAIGHT : LOWER_STRAIGHT;
        VoxelShape inner = upper ? UPPER_INNER : LOWER_INNER;
        VoxelShape outer = upper ? UPPER_OUTER : LOWER_OUTER;

        // Rendering rotates top halves 180 degrees around X (both Y and Z flip).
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
                // Match the placed renderer's facing, corner and half orientation.
                int steps = Math.floorMod(modelYRotation(facing, shape, half), 360) / 90;

                cache[shape.ordinal()][horizontalIndex(facing)] = SlopeGrid.rotateClockwise(base, steps);
            }
        }

        return cache;
    }

    private final Variant variant;

    public Variant variant() { return variant; }

    public ShallowSlopeBlock(Properties settings, Variant variant) {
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

        // Stairs-style half placement:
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

    /**
     * Stairs-style corner detection.
     */
    private SlopeShape computeCornerShape(BlockState state, BlockGetter world, BlockPos pos) {
        Direction facing = state.getValue(FACING);

        // --- Check in front for INNER corners ---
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

        // --- Check behind for OUTER corners ---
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

    /**
     * Prevents creating inner/outer corners when a matching slope continues straight through the corner cell.
     */
    private boolean isDifferentOrientation(BlockState state, BlockGetter world, BlockPos pos, Direction dir) {
        BlockState other = world.getBlockState(pos.relative(dir));
        return !(isSameVariantSlope(other, state) && other.getValue(FACING) == state.getValue(FACING));
    }

    private boolean isSameVariantSlope(BlockState otherState, BlockState selfState) {
        if (!(otherState.getBlock() instanceof ShallowSlopeBlock other)) {
            return false;
        }
        if (other.variant != this.variant) {
            return false;
        }
        // Only connect corners within the same half (top/bottom), like vanilla stairs.
        return otherState.getValue(HALF) == selfState.getValue(HALF);
    }

    // --- Voxel helpers ---------------------------------------------------------

    private static VoxelShape createSteppedSlopeX(double baseY, double rise) {
        VoxelShape shape = Shapes.empty();
        double step = 1.0 / STEPS;
        double stepRise = rise / STEPS;

        // Wedge profile along X (east-west): low on EAST (x=1), high on WEST (x=0).
        // Each slice is a full Z strip (0..1).
        for (int i = 0; i < STEPS; i++) {
            double minX = i * step;
            double maxX = (i + 1) * step;

            // Height decreases as x increases, so the last slice hits baseY exactly.
            double maxY = (baseY + rise) - stepRise * (i + 1);

            shape = Shapes.or(
                    shape,
                    Shapes.box(minX, 0.0, 0.0, maxX, maxY, 1.0)
            );
        }

        // Peak face at the WEST edge to hit the exact target height.
        shape = Shapes.or(
                shape,
                Shapes.box(0.0, 0.0, 0.0, step, baseY + rise, 1.0)
        );

        return shape;
    }

    private static VoxelShape createInnerFromStraight(VoxelShape straight) {
        VoxelShape rotated = SlopeGrid.rotateClockwise(straight, 3);
        return Shapes.or(straight, rotated);
    }

    private static VoxelShape createOuterFromStraight(VoxelShape straight) {
        // The rendered outer profile is min(1-x, 1-z); the inner is max(1-x, z).
        VoxelShape rotated = SlopeGrid.rotateClockwise(straight, 1);
        return Shapes.join(straight, rotated, BooleanOp.AND);
    }

    /**
     * Maps your blockstate render pattern to quarter-turn steps.
     * In your JSON: facing=EAST uses y=0; SOUTH y=90; WEST y=180; NORTH y=270.
     */
    private static int yStepsForFacing(Direction facing) {
        return switch (facing) {
            case EAST -> 0;
            case SOUTH -> 1;
            case WEST -> 2;
            case NORTH -> 3;
            default -> 0;
        };
    }

    /** One orientation contract for placed rendering, previews, outline and collision. */
    public static int modelYRotation(Direction facing, SlopeShape shape, Half half) {
        return SlopeOrientation.shallow(facing,half,shape);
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
