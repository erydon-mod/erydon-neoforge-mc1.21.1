package com.oliver.erydon.block;

import com.oliver.erydon.item.PickedBlockProperties;
import com.oliver.erydon.util.BlockStateTagHelper;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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

@SuppressWarnings("deprecation")
public class LayerMultifaceBlock extends Block implements StackableLayer {

    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS; // 1..8
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    // Covered faces (all 6)
    public static final BooleanProperty NORTH = BooleanProperty.create("north");
    public static final BooleanProperty SOUTH = BooleanProperty.create("south");
    public static final BooleanProperty EAST  = BooleanProperty.create("east");
    public static final BooleanProperty WEST  = BooleanProperty.create("west");
    public static final BooleanProperty UP    = BooleanProperty.create("up");
    public static final BooleanProperty DOWN  = BooleanProperty.create("down");

    // Vertical face shapes per direction
    private static final VoxelShape[][] V_FACE = new VoxelShape[4][8]; // [dirIndex][layers-1]
    // Horizontal shapes
    private static final VoxelShape[] H_BOTTOM = new VoxelShape[8];
    private static final VoxelShape[] H_TOP = new VoxelShape[8];

    // Combined shapes for a 6-bit mask (0..63) at each layer thickness
    private static final VoxelShape[][] SHAPES = new VoxelShape[64][8];
    private static final boolean SHARE_TARGET_SHAPES = Boolean.parseBoolean(System.getProperty("erydon.perf.share_light_layer_shapes", "true"));

    /**
     * Raycast helper shape:
     * A small internal "post" so the block is always targetable from above/below,
     * without turning raycast into a full cube (which steals clicks meant for adjacent blocks).
     *
     * Bonus: players can deliberately click a specific side of this post to choose the face to cover.
     */
    private static final VoxelShape TARGET_POST = Block.box(6, 0, 6, 10, 16, 10);

    static {
        for (int i = 1; i <= 8; i++) {
            int d = i * 2; // 2..16 px

            // Vertical veneers
            V_FACE[idx(Direction.NORTH)][i - 1] = Block.box(0, 0, 0, 16, 16, d);
            V_FACE[idx(Direction.SOUTH)][i - 1] = Block.box(0, 0, 16 - d, 16, 16, 16);
            V_FACE[idx(Direction.WEST)][i - 1]  = Block.box(0, 0, 0, d, 16, 16);
            V_FACE[idx(Direction.EAST)][i - 1]  = Block.box(16 - d, 0, 0, 16, 16, 16);

            // Horizontal veneers
            H_BOTTOM[i - 1] = Block.box(0, 0, 0, 16, d, 16);
            H_TOP[i - 1] = Block.box(0, 16 - d, 0, 16, 16, 16);

            for (int mask = 0; mask < 64; mask++) {
                VoxelShape s = Shapes.empty();

                if ((mask & bit(Direction.NORTH)) != 0) s = Shapes.or(s, V_FACE[idx(Direction.NORTH)][i - 1]);
                if ((mask & bit(Direction.SOUTH)) != 0) s = Shapes.or(s, V_FACE[idx(Direction.SOUTH)][i - 1]);
                if ((mask & bit(Direction.EAST))  != 0) s = Shapes.or(s, V_FACE[idx(Direction.EAST)][i - 1]);
                if ((mask & bit(Direction.WEST))  != 0) s = Shapes.or(s, V_FACE[idx(Direction.WEST)][i - 1]);

                if ((mask & bit(Direction.DOWN)) != 0) s = Shapes.or(s, H_BOTTOM[i - 1]);
                if ((mask & bit(Direction.UP))   != 0) s = Shapes.or(s, H_TOP[i - 1]);

                SHAPES[mask][i - 1] = s;
            }
        }
    }

    private static int idx(Direction d) {
        return switch (d) {
            case SOUTH -> 1;
            case WEST  -> 2;
            case EAST  -> 3;
            default    -> 0; // NORTH + verticals
        };
    }

    private static int bit(Direction d) {
        return switch (d) {
            case NORTH -> 1;
            case SOUTH -> 2;
            case EAST  -> 4;
            case WEST  -> 8;
            case UP    -> 16;
            case DOWN  -> 32;
            default -> 0;
        };
    }

    private static BooleanProperty prop(Direction d) {
        return switch (d) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            case UP -> UP;
            case DOWN -> DOWN;
            default -> throw new IllegalArgumentException("Unexpected direction: " + d);
        };
    }

    public LayerMultifaceBlock(Properties settings) {
        super(settings.noOcclusion());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(LAYERS, 1)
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
        builder.add(LAYERS, WATERLOGGED, NORTH, SOUTH, EAST, WEST, UP, DOWN);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return true;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return targetingShape(state);
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return targetingShape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeFor(state);
    }

    private static VoxelShape targetingShape(BlockState state) {
        return SHARE_TARGET_SHAPES ? TargetShapes.SHAPES[faceMask(state)][state.getValue(LAYERS) - 1]
                : Shapes.or(shapeFor(state), TARGET_POST);
    }

    private static final class TargetShapes {
        private static final VoxelShape[][] SHAPES = makeShapes();

        private static VoxelShape[][] makeShapes() {
            VoxelShape[][] targets = new VoxelShape[64][8];
            for (int mask = 0; mask < targets.length; mask++) {
                for (int layers = 0; layers < targets[mask].length; layers++) {
                    targets[mask][layers] = Shapes.or(LayerMultifaceBlock.SHAPES[mask][layers], TARGET_POST);
                }
            }
            return targets;
        }
    }

    private static VoxelShape shapeFor(BlockState state) {
        int mask = faceMask(state);
        int layers = state.getValue(LAYERS);
        return SHAPES[mask][layers - 1];
    }

    private static int faceMask(BlockState s) {
        int m = 0;
        if (s.getValue(NORTH)) m |= bit(Direction.NORTH);
        if (s.getValue(SOUTH)) m |= bit(Direction.SOUTH);
        if (s.getValue(EAST))  m |= bit(Direction.EAST);
        if (s.getValue(WEST))  m |= bit(Direction.WEST);
        if (s.getValue(UP))    m |= bit(Direction.UP);
        if (s.getValue(DOWN))  m |= bit(Direction.DOWN);
        return m;
    }

    static int lightBlockedFaces(BlockState state) {
        int mask = faceMask(state);
        if (mask == 0) return 0;
        int layers = state.getValue(LAYERS);
        // Two opposing veneers at half thickness or more fill the entire cell.
        if (layers == 8 || (layers >= 4 && ((mask & 3) == 3 || (mask & 12) == 12 || (mask & 48) == 48))) {
            return StoneLightOcclusion.ALL_FACES;
        }
        int result = 0;
        if ((mask & bit(Direction.NORTH)) != 0) result |= StoneLightOcclusion.bit(Direction.NORTH);
        if ((mask & bit(Direction.SOUTH)) != 0) result |= StoneLightOcclusion.bit(Direction.SOUTH);
        if ((mask & bit(Direction.WEST)) != 0) result |= StoneLightOcclusion.bit(Direction.WEST);
        if ((mask & bit(Direction.EAST)) != 0) result |= StoneLightOcclusion.bit(Direction.EAST);
        if ((mask & bit(Direction.UP)) != 0) result |= StoneLightOcclusion.bit(Direction.UP);
        if ((mask & bit(Direction.DOWN)) != 0) result |= StoneLightOcclusion.bit(Direction.DOWN);
        return result;
    }

    static Direction singleVerticalFace(BlockState state) {
        return switch (faceMask(state)) {
            case 1 -> Direction.NORTH;
            case 2 -> Direction.SOUTH;
            case 4 -> Direction.EAST;
            case 8 -> Direction.WEST;
            default -> null;
        };
    }

    /**
     * Returns the boundary face of THIS block position if the hit is on a boundary plane.
     * Otherwise returns null.
     */
    private static Direction boundaryFaceFromHitPos(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Vec3 hit = ctx.getClickLocation();

        double rx = hit.x - pos.getX(); // 0..1-ish
        double ry = hit.y - pos.getY();
        double rz = hit.z - pos.getZ();

        return MultifacePlacement.touchingFace(ctx.getClickedFace(), rx, ry, rz);
    }

    private static boolean isAdjacentFaceClick(BlockPlaceContext ctx) {
        Direction boundary = boundaryFaceFromHitPos(ctx);
        return boundary != null && boundary == ctx.getClickedFace().getOpposite();
    }

    /**
     * If this is an adjacent-face click, returns the face of THIS block that touches the clicked neighbor.
     */
    private static Direction adjacentClickedFace(BlockPlaceContext ctx) {
        return boundaryFaceFromHitPos(ctx);
    }

    /**
     * Face selection rule (v6):
     * 1) If clicking an ADJACENT block face -> cover the touching face (ctx.getSide().getOpposite()).
     * 2) Else, if clicking THIS block (post/veneer), and ctx.getSide() is a valid direction -> cover that side.
     *    This makes the center post a deliberate "choose side" tool.
     * 3) Else (rare) -> choose face most opposite to player POSITION (approximated using look vector).
     *    IMPORTANT: we use LOOK (not opposite) so the chosen face is AWAY from the player.
     */
    private static Direction requestedFace(BlockState state, BlockPlaceContext ctx) {
        if (isAdjacentFaceClick(ctx)) {
            return adjacentClickedFace(ctx);
        }

        Direction side = ctx.getClickedFace();
        // If you clicked the post or an existing veneer, "side" is the face you clicked.
        // Using it directly makes left/right (and up/down) selection predictable.
        if (side != null) {
            // side can be any of the 6.
            return side;
        }

        return bestAwayFromPlayerAvailableFace(state, ctx.getPlayer());
    }

    private static Direction bestAwayFromPlayerAvailableFace(BlockState state, Player p) {
        if (p == null) {
            // stable fallback order
            if (!state.getValue(SOUTH)) return Direction.SOUTH;
            if (!state.getValue(NORTH)) return Direction.NORTH;
            if (!state.getValue(WEST))  return Direction.WEST;
            if (!state.getValue(EAST))  return Direction.EAST;
            if (!state.getValue(DOWN))  return Direction.DOWN;
            if (!state.getValue(UP))    return Direction.UP;
            return null;
        }

        // Player is (almost always) looking at the block when placing.
        // Using LOOK (not opposite) selects the face that points away from the player.
        Vec3 look = p.getViewVector(1.0f);

        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN};
        double bestScore = -9999;
        Direction best = null;

        for (Direction d : dirs) {
            if (state.getValue(prop(d))) continue;

            Vec3 n = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
            double score = n.dot(look);

            if (score > bestScore) {
                bestScore = score;
                best = d;
            }
        }
        return best;
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        return editedState(state, ctx) != null;
    }

    private BlockState editedState(BlockState state, BlockPlaceContext ctx) {
        if (ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown()) {
            return StackableLayer.canThickenClickedLayer(state, ctx)
                    ? state.setValue(LAYERS, state.getValue(LAYERS) + 1) : null;
        }
        if (!ctx.getItemInHand().is(asItem())) return null;
        Direction face = requestedFace(state, ctx);
        return face != null && !state.getValue(prop(face)) ? state.setValue(prop(face), true) : null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockState existing = ctx.getLevel().getBlockState(pos);

        if (existing.is(this)) {
            return editedState(existing, ctx);
        }

        // New placement: start with exactly one face
        boolean water = ctx.getLevel().getFluidState(pos).getType() == Fluids.WATER;
        BlockState s = this.defaultBlockState()
                .setValue(WATERLOGGED, water)
                .setValue(LAYERS, 1);

        Direction first = requestedFace(s, ctx);
        if (first == null) first = Direction.SOUTH;

        s = s.setValue(prop(first), true);
        return PickedBlockProperties.copiedFaces(ctx.getItemInHand())
                ? BlockStateTagHelper.applyBlockStateTag(s, ctx.getItemInHand()) : s;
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
