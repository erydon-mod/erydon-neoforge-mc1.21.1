package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;

import java.util.Locale;

/**
 * 90° slope block (single block id per stem) with stairs-style corner logic:
 * - shape: straight / inner_left / inner_right / outer_left / outer_right
 * - facing: horizontal
 * - half: bottom/top (top is upside-down placement)
 *
 * Rendering and cached interaction shapes share SlopeOrientation.
 * The top half rotates 180 degrees around X before its Y orientation.
 */
public class SlopeBlock extends Block implements SimpleWaterloggedBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<SlopeShape> SHAPE = EnumProperty.create("shape", SlopeShape.class);
    public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final Direction[] HORIZONTALS = new Direction[]{
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    // --- Voxel resolution -----------------------------------------------------
    // 16 = chunkier but clean & fast
    // 32 = closer to your original exports
    private static final int VOXEL_STEPS = 16;
    private static final double STEP = 1.0D / VOXEL_STEPS;

    /**
     * Cached shapes: [halfIndex][shapeOrdinal][facingIndex]
     * halfIndex: 0 = BOTTOM, 1 = TOP
     */
    private static final VoxelShape[][][] SHAPE_CACHE = buildShapeCache();

    public SlopeBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(
                this.stateDefinition.any()
                        .setValue(FACING, Direction.NORTH)
                        .setValue(SHAPE, SlopeShape.STRAIGHT)
                        .setValue(HALF, Half.BOTTOM)
                        .setValue(WATERLOGGED, false)
        );
    }

    // ----- Placement / neighbor updates ---------------------------------------

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();

        FluidState fluidState = ctx.getLevel().getFluidState(ctx.getClickedPos());
        boolean waterlogged = fluidState.getType() == Fluids.WATER;

        boolean top = ctx.getClickedFace() == Direction.DOWN
                || (ctx.getClickedFace() != Direction.UP && ctx.getClickLocation().y - (double) ctx.getClickedPos().getY() > 0.5D);

        BlockState placed = this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(HALF, top ? Half.TOP : Half.BOTTOM)
                .setValue(SHAPE, SlopeShape.STRAIGHT)
                .setValue(WATERLOGGED, waterlogged);

        return getStateWithShape(placed, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor world,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        if (direction.getAxis().isHorizontal()) {
            return getStateWithShape(state, world, pos);
        }
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    private BlockState getStateWithShape(BlockState state, BlockGetter world, BlockPos pos) {
        return state.setValue(SHAPE, computeCornerShape(state, world, pos));
    }

    /**
     * Matches your shallow-slope convention:
     * - front check produces INNER corners
     * - back check produces OUTER corners
     */
    private SlopeShape computeCornerShape(BlockState state, BlockGetter world, BlockPos pos) {
        Direction facing = state.getValue(FACING);

        // --- front => INNER ---
        BlockState front = world.getBlockState(pos.relative(facing));
        if (isSameSlope(front, state)) {
            Direction frontFacing = front.getValue(FACING);
            if (frontFacing.getAxis() != facing.getAxis()
                    && isDifferentOrientation(state, world, pos, frontFacing.getOpposite())) {
                return (frontFacing == facing.getCounterClockWise())
                        ? SlopeShape.INNER_LEFT
                        : SlopeShape.INNER_RIGHT;
            }
        }

        // --- back => OUTER ---
        BlockState back = world.getBlockState(pos.relative(facing.getOpposite()));
        if (isSameSlope(back, state)) {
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
        BlockState neighbor = world.getBlockState(pos.relative(dir));
        return !(isSameSlope(neighbor, state) && neighbor.getValue(FACING) == state.getValue(FACING));
    }

    private boolean isSameSlope(BlockState other, BlockState self) {
        return other.getBlock() instanceof SlopeBlock && other.getValue(HALF) == self.getValue(HALF);
    }

    // ----- Shapes (outline / collision) ---------------------------------------

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getCachedShape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getCachedShape(state);
    }

    private static VoxelShape getCachedShape(BlockState state) {
        int halfIndex = (state.getValue(HALF) == Half.TOP) ? 1 : 0;
        int shapeIndex = state.getValue(SHAPE).ordinal();
        int facingIndex = horizontalIndex(state.getValue(FACING));
        return SHAPE_CACHE[halfIndex][shapeIndex][facingIndex];
    }

    private static int horizontalIndex(Direction dir) {
        return switch (dir) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    // ----- Rotation / mirroring ----------------------------------------------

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


    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE, HALF, WATERLOGGED);
    }

    // ----- Cache build (procedural voxels) ------------------------------------

    private static VoxelShape[][][] buildShapeCache() {
        VoxelShape[][][] cache = new VoxelShape[2][SlopeShape.values().length][4];

        for (int halfIndex = 0; halfIndex < 2; halfIndex++) {
            Half half = (halfIndex == 1) ? Half.TOP : Half.BOTTOM;
            int xRot = (half == Half.TOP) ? 180 : 0;

            for (SlopeShape shape : SlopeShape.values()) {
                for (Direction facing : HORIZONTALS) {
                    int yRot = modelYRotationDegrees(facing, half, shape);
                    cache[halfIndex][shape.ordinal()][horizontalIndex(facing)] =
                            buildGeneratedShape(shape, xRot, yRot);
                }
            }
        }

        return cache;
    }

    private static VoxelShape buildGeneratedShape(SlopeShape shape, int xRot, int yRot) {
        return switch (shape) {
            case STRAIGHT -> buildStraight(xRot, yRot);
            case OUTER_LEFT, OUTER_RIGHT -> buildOuter(xRot, yRot);
            case INNER_LEFT, INNER_RIGHT -> buildInner(xRot, yRot);
        };
    }

    /** STRAIGHT: ramp (X shrinks with Y), Z full. */
    private static VoxelShape buildStraight(int xRot, int yRot) {
        VoxelShape out = Shapes.empty();

        for (int y = 0; y < VOXEL_STEPS; y++) {
            double y0 = y * STEP;
            double y1 = (y + 1) * STEP;

            double x1 = (VOXEL_STEPS - y) * STEP;
            out = unionTransformed(out, 0, y0, 0, x1, y1, 1, xRot, yRot);
        }

        return out.optimize();
    }

    /** OUTER: corner pyramid (X and Z both shrink with Y). */
    private static VoxelShape buildOuter(int xRot, int yRot) {
        VoxelShape out = Shapes.empty();

        for (int y = 0; y < VOXEL_STEPS; y++) {
            double y0 = y * STEP;
            double y1 = (y + 1) * STEP;

            double span = (VOXEL_STEPS - y) * STEP;
            out = unionTransformed(out, 0, y0, 0, span, y1, span, xRot, yRot);
        }

        return out.optimize();
    }

    /**
     * INNER: ramp union back-fill.
     * Back-fill is: Z >= Y (layer-aligned), which matches “even interval slices”.
     */
    private static VoxelShape buildInner(int xRot, int yRot) {
        VoxelShape out = Shapes.empty();

        for (int y = 0; y < VOXEL_STEPS; y++) {
            double y0 = y * STEP;
            double y1 = (y + 1) * STEP;

            // ramp
            double x1 = (VOXEL_STEPS - y) * STEP;
            out = unionTransformed(out, 0, y0, 0, x1, y1, 1, xRot, yRot);

            // back-fill (Z starts at this layer)
            double z0 = y * STEP;
            out = unionTransformed(out, 0, y0, z0, 1, y1, 1, xRot, yRot);
        }

        return out.optimize();
    }

    /**
     * Union a cuboid after applying the same X/Y rotations as your blockstates.
     * Rotation order: X then Y.
     */
    private static VoxelShape unionTransformed(
            VoxelShape out,
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            int xRot, int yRot
    ) {
        // X rotation (180): flip Y and Z
        if (xRot == 180) {
            double nMinY = 1.0D - maxY;
            double nMaxY = 1.0D - minY;
            double nMinZ = 1.0D - maxZ;
            double nMaxZ = 1.0D - minZ;
            minY = nMinY; maxY = nMaxY;
            minZ = nMinZ; maxZ = nMaxZ;
        }

        // Y rotation (0/90/180/270): rotate clockwise around vertical axis
        int ySteps = (((yRot % 360) + 360) % 360) / 90;
        for (int s = 0; s < ySteps; s++) {
            double nMinX = 1.0D - maxZ;
            double nMaxX = 1.0D - minZ;
            double nMinZ = minX;
            double nMaxZ = maxX;
            minX = nMinX; maxX = nMaxX;
            minZ = nMinZ; maxZ = nMaxZ;
        }

        return Shapes.or(out, Shapes.box(minX, minY, minZ, maxX, maxY, maxZ));
    }

    /** The placed renderer, preview, outline and collision use the same mapping. */
    public static int modelYRotationDegrees(Direction facing, Half half, SlopeShape shape) {
        return SlopeOrientation.standard(facing,half,shape);
    }

    private static int strikeExtraYDegrees(Direction facing, Half half, SlopeShape shape) {
        // 180° strike overrides
        if (half == Half.BOTTOM) {
            if (facing == Direction.EAST && shape == SlopeShape.INNER_RIGHT) return 180;
            if (facing == Direction.NORTH && shape == SlopeShape.INNER_RIGHT) return 180;
            if (facing == Direction.WEST && shape == SlopeShape.OUTER_LEFT) return 180;
            if (facing == Direction.NORTH && shape == SlopeShape.OUTER_LEFT) return 180;
            if (facing == Direction.SOUTH && shape == SlopeShape.OUTER_LEFT) return 180;
            if (facing == Direction.SOUTH && shape == SlopeShape.INNER_RIGHT) return 180;
            if (facing == Direction.WEST  && shape == SlopeShape.INNER_RIGHT) return 180;
            if (facing == Direction.EAST  && shape == SlopeShape.OUTER_LEFT)  return 180;

            return 0;
        }

// TOP (upside-down) specific strike overrides

// Outer (keep your existing behaviour)
        if (facing == Direction.SOUTH && shape == SlopeShape.OUTER_LEFT) return 90;   // CW

        if (facing == Direction.NORTH && shape == SlopeShape.OUTER_LEFT) return 90;   // CW
        if (facing == Direction.EAST && shape == SlopeShape.OUTER_LEFT) return 90;    // CW
        if (facing == Direction.EAST  && shape == SlopeShape.OUTER_RIGHT) return 270; // 90° CCW
        if (facing == Direction.SOUTH && shape == SlopeShape.OUTER_RIGHT) return 270;
        if (facing == Direction.WEST && shape == SlopeShape.OUTER_RIGHT) return 270;
        if (facing == Direction.NORTH && shape == SlopeShape.OUTER_RIGHT) return 270; // 90° CCW
        if (facing == Direction.WEST  && shape == SlopeShape.OUTER_LEFT)  return 90;  // 90° CW


// Inner: this is the underlying pattern we've been chasing
// - inner_left needs +90 CW
// - inner_right needs +90 CCW
        if (shape == SlopeShape.INNER_LEFT)  return 90;   // CW
        if (shape == SlopeShape.INNER_RIGHT) return 270;  // CCW

        return 0;


    }


    /** y mapping used in your existing blockstates: east=0, south=90, west=180, north=270 */
    private static int yForFacing(Direction facing) {
        return switch (facing) {
            case EAST -> 0;
            case SOUTH -> 90;
            case WEST -> 180;
            case NORTH -> 270;
            default -> 0;
        };
    }

    // ----- Enum ----------------------------------------------------------------

    public enum SlopeShape implements StringRepresentable {
        STRAIGHT,
        INNER_LEFT,
        INNER_RIGHT,
        OUTER_LEFT,
        OUTER_RIGHT;

        @Override
        public String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
