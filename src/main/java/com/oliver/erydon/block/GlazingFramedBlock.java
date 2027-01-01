package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

import static com.oliver.erydon.block.FramedGlazingShapes.bit;

@SuppressWarnings("deprecation")
public class GlazingFramedBlock extends Block implements SimpleWaterloggedBlock {

    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final BooleanProperty NORTH = BooleanProperty.create("north");
    public static final BooleanProperty SOUTH = BooleanProperty.create("south");
    public static final BooleanProperty EAST = BooleanProperty.create("east");
    public static final BooleanProperty WEST = BooleanProperty.create("west");
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");

    private static final VoxelShape NORTH_SHAPE = Block.box(0, 0, 0, 16, 16, 1);
    private static final VoxelShape SOUTH_SHAPE = Block.box(0, 0, 15, 16, 16, 16);
    private static final VoxelShape WEST_SHAPE = Block.box(0, 0, 0, 1, 16, 16);
    private static final VoxelShape EAST_SHAPE = Block.box(15, 0, 0, 16, 16, 16);
    private static final VoxelShape TOP_SHAPE = Block.box(0, 15, 0, 16, 16, 16);
    private static final VoxelShape BOTTOM_SHAPE = Block.box(0, 0, 0, 16, 1, 16);
    private static final VoxelShape[] CULLING = new VoxelShape[64];

    private static final double FACE_EPS = 1.0e-2;

    static {
        for (int mask = 0; mask < 64; mask++) {
            VoxelShape shape = Shapes.empty();

            if ((mask & bit(Direction.NORTH)) != 0) shape = Shapes.or(shape, NORTH_SHAPE);
            if ((mask & bit(Direction.SOUTH)) != 0) shape = Shapes.or(shape, SOUTH_SHAPE);
            if ((mask & bit(Direction.EAST)) != 0) shape = Shapes.or(shape, EAST_SHAPE);
            if ((mask & bit(Direction.WEST)) != 0) shape = Shapes.or(shape, WEST_SHAPE);
            if ((mask & bit(Direction.UP)) != 0) shape = Shapes.or(shape, TOP_SHAPE);
            if ((mask & bit(Direction.DOWN)) != 0) shape = Shapes.or(shape, BOTTOM_SHAPE);

            CULLING[mask] = Shapes.or(shape, FramedGlazingShapes.TARGET_POST);
        }
    }

    public GlazingFramedBlock(Properties settings) {
        super(settings.noOcclusion());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(WATERLOGGED, false)
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(EAST, false)
                .setValue(WEST, false)
                .setValue(UP, false)
                .setValue(DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WATERLOGGED, NORTH, SOUTH, EAST, WEST, UP, DOWN);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return true;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return FramedGlazingShapes.flat(faceMask(state), true);
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return FramedGlazingShapes.flat(faceMask(state), true);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return FramedGlazingShapes.flat(faceMask(state), false);
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        if (!ctx.getItemInHand().is(this.asItem()) || faceCount(state) >= 6) {
            return false;
        }

        // Clicking a pane edge should place into the next block instead of adding to this one.
        // The center helper post still works for same-block additions.
        if (isPaneEdgeClick(ctx)) {
            return false;
        }

        Direction want = requestedFace(state, ctx);
        return want != null && !state.getValue(prop(want));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockState existing = ctx.getLevel().getBlockState(pos);

        if (existing.is(this)) {
            return nextState(existing, ctx);
        }

        boolean water = ctx.getLevel().getFluidState(pos).getType() == Fluids.WATER;
        BlockState state = this.defaultBlockState().setValue(WATERLOGGED, water);

        // First placement uses the player's look direction so the pane appears on the far side.
        Direction first = bestAwayFromPlayerAvailableFace(state, ctx.getPlayer());
        if (first == null) {
            first = Direction.SOUTH;
        }

        return state.setValue(prop(first), true);
    }

    private BlockState nextState(BlockState state, BlockPlaceContext ctx) {
        if (faceCount(state) >= 6) {
            return state;
        }

        Direction want = requestedFace(state, ctx);
        if (want != null && !state.getValue(prop(want))) {
            return state.setValue(prop(want), true);
        }

        return state;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return withFaceMask(state, rotateMask(faceMask(state), rotation));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return withFaceMask(state, mirrorMask(faceMask(state), mirror));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour,
                                                LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        return super.updateShape(state, dir, neighbour, world, pos, neighbourPos);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return CULLING[faceMask(state)];
    }

    public static boolean mayOverhang(BlockState state) {
        return faceMask(state) != 0;
    }

    private static int faceMask(BlockState state) {
        int mask = 0;
        if (state.getValue(NORTH)) mask |= bit(Direction.NORTH);
        if (state.getValue(SOUTH)) mask |= bit(Direction.SOUTH);
        if (state.getValue(EAST)) mask |= bit(Direction.EAST);
        if (state.getValue(WEST)) mask |= bit(Direction.WEST);
        if (state.getValue(UP)) mask |= bit(Direction.UP);
        if (state.getValue(DOWN)) mask |= bit(Direction.DOWN);
        return mask;
    }

    private static int faceCount(BlockState state) {
        int count = 0;
        if (state.getValue(NORTH)) count++;
        if (state.getValue(SOUTH)) count++;
        if (state.getValue(EAST)) count++;
        if (state.getValue(WEST)) count++;
        if (state.getValue(UP)) count++;
        if (state.getValue(DOWN)) count++;
        return count;
    }


    private static BooleanProperty prop(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            case UP -> UP;
            case DOWN -> DOWN;
            default -> throw new IllegalArgumentException("Unexpected direction: " + direction);
        };
    }

    private static Direction requestedFace(BlockState state, BlockPlaceContext ctx) {
        if (isAdjacentFaceClick(ctx)) {
            return adjacentClickedFace(ctx);
        }

        Direction side = ctx.getClickedFace();
        if (side != null) {
            return side;
        }

        return bestAwayFromPlayerAvailableFace(state, ctx.getPlayer());
    }

    private static Direction bestAwayFromPlayerAvailableFace(BlockState state, Player player) {
        if (player == null) {
            if (!state.getValue(SOUTH)) return Direction.SOUTH;
            if (!state.getValue(NORTH)) return Direction.NORTH;
            if (!state.getValue(WEST)) return Direction.WEST;
            if (!state.getValue(EAST)) return Direction.EAST;
            if (!state.getValue(DOWN)) return Direction.DOWN;
            if (!state.getValue(UP)) return Direction.UP;
            return null;
        }

        Vec3 look = player.getViewVector(1.0f);
        Direction[] directions = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN};

        double bestScore = -9999.0;
        Direction best = null;

        for (Direction direction : directions) {
            if (state.getValue(prop(direction))) {
                continue;
            }

            Vec3 normal = new Vec3(direction.getStepX(), direction.getStepY(), direction.getStepZ());
            double score = normal.dot(look);
            if (score > bestScore) {
                bestScore = score;
                best = direction;
            }
        }

        return best;
    }

    private static Direction boundaryFaceFromHitPos(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Vec3 hit = ctx.getClickLocation();

        double rx = hit.x - pos.getX();
        double ry = hit.y - pos.getY();
        double rz = hit.z - pos.getZ();

        Direction best = null;
        double bestDist = FACE_EPS + 1.0;

        best = closerBoundary(best, bestDist, Direction.WEST, Math.abs(rx - 0.0));
        if (best != null) bestDist = boundaryDistance(best, rx, ry, rz);

        Direction east = closerBoundary(best, bestDist, Direction.EAST, Math.abs(rx - 1.0));
        if (east != best) {
            best = east;
            bestDist = boundaryDistance(best, rx, ry, rz);
        }

        Direction down = closerBoundary(best, bestDist, Direction.DOWN, Math.abs(ry - 0.0));
        if (down != best) {
            best = down;
            bestDist = boundaryDistance(best, rx, ry, rz);
        }

        Direction up = closerBoundary(best, bestDist, Direction.UP, Math.abs(ry - 1.0));
        if (up != best) {
            best = up;
            bestDist = boundaryDistance(best, rx, ry, rz);
        }

        Direction north = closerBoundary(best, bestDist, Direction.NORTH, Math.abs(rz - 0.0));
        if (north != best) {
            best = north;
            bestDist = boundaryDistance(best, rx, ry, rz);
        }

        Direction south = closerBoundary(best, bestDist, Direction.SOUTH, Math.abs(rz - 1.0));
        if (south != best) {
            best = south;
        }

        return best;
    }

    private static Direction closerBoundary(Direction currentBest, double currentBestDist, Direction candidate, double candidateDist) {
        if (candidateDist > FACE_EPS) {
            return currentBest;
        }
        if (currentBest == null) {
            return candidate;
        }
        if (candidateDist + 1.0e-6 < currentBestDist) {
            return candidate;
        }
        if (Math.abs(candidateDist - currentBestDist) <= 1.0e-6
                && candidate.getAxis() == Direction.Axis.Y
                && currentBest.getAxis() != Direction.Axis.Y) {
            return candidate;
        }
        return currentBest;
    }

    private static double boundaryDistance(Direction direction, double rx, double ry, double rz) {
        return switch (direction) {
            case WEST -> Math.abs(rx - 0.0);
            case EAST -> Math.abs(rx - 1.0);
            case DOWN -> Math.abs(ry - 0.0);
            case UP -> Math.abs(ry - 1.0);
            case NORTH -> Math.abs(rz - 0.0);
            case SOUTH -> Math.abs(rz - 1.0);
            default -> FACE_EPS + 1.0;
        };
    }

    private static boolean isPaneEdgeClick(BlockPlaceContext ctx) {
        Direction boundary = boundaryFaceFromHitPos(ctx);
        if (boundary == null) {
            return false;
        }

        // Top/bottom clicks on the center helper post should still edit this block.
        if (boundary == Direction.UP || boundary == Direction.DOWN) {
            BlockPos pos = ctx.getClickedPos();
            Vec3 hit = ctx.getClickLocation();
            double rx = hit.x - pos.getX();
            double rz = hit.z - pos.getZ();

            return rx < 0.375 || rx > 0.625 || rz < 0.375 || rz > 0.625;
        }

        return true;
    }

    private static boolean isAdjacentFaceClick(BlockPlaceContext ctx) {
        Direction boundary = boundaryFaceFromHitPos(ctx);
        return boundary != null && boundary == ctx.getClickedFace().getOpposite();
    }

    private static Direction adjacentClickedFace(BlockPlaceContext ctx) {
        return boundaryFaceFromHitPos(ctx);
    }

    private static BlockState withFaceMask(BlockState state, int mask) {
        return state
                .setValue(NORTH, (mask & bit(Direction.NORTH)) != 0)
                .setValue(SOUTH, (mask & bit(Direction.SOUTH)) != 0)
                .setValue(EAST, (mask & bit(Direction.EAST)) != 0)
                .setValue(WEST, (mask & bit(Direction.WEST)) != 0)
                .setValue(UP, (mask & bit(Direction.UP)) != 0)
                .setValue(DOWN, (mask & bit(Direction.DOWN)) != 0);
    }

    private static int rotateMask(int mask, Rotation rotation) {
        int rotatedMask = 0;
        for (Direction direction : Direction.values()) {
            if ((mask & bit(direction)) != 0) {
                rotatedMask |= bit(rotateDirection(direction, rotation));
            }
        }
        return rotatedMask;
    }

    private static int mirrorMask(int mask, Mirror mirror) {
        int mirroredMask = 0;
        for (Direction direction : Direction.values()) {
            if ((mask & bit(direction)) != 0) {
                mirroredMask |= bit(mirror.mirror(direction));
            }
        }
        return mirroredMask;
    }

    private static Direction rotateDirection(Direction direction, Rotation rotation) {
        return direction.getAxis().isHorizontal() ? rotation.rotate(direction) : direction;
    }
}
