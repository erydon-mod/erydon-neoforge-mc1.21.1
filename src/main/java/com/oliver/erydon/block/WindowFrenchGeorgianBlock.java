package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.state.ClusterManualLockState;
import com.oliver.erydon.state.AuthoredBlockSettings;
import net.minecraft.server.level.ServerLevel;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public class WindowFrenchGeorgianBlock extends Block implements ClusterRebuildableBlock {

    public static final int FRAME_DEPTH_PIXELS = 4;
    private static final double FRAME_DEPTH = FRAME_DEPTH_PIXELS / 16.0;
    private static final String MANUAL_LOCK_SCOPE = ClusterManualLockState.WINDOW_FRENCH_GEORGIAN_SCOPE;

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<DoorHingeSide> HINGE = BlockStateProperties.DOOR_HINGE;
    public static final EnumProperty<SillSide> SILL_SIDE = EnumProperty.create("sill_side", SillSide.class);
    public static final EnumProperty<WindowArchBlock.Glass> GLASS = WindowArchBlock.GLASS;
    public static final EnumProperty<Corner> CORNER = EnumProperty.create("corner", Corner.class);

    public enum SillSide implements StringRepresentable {
        OUTWARD("outward"), INWARD("inward"), NONE("none");
        private final String name;
        SillSide(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
    }

    // Prevent re-entrant cluster sync loops when we update many blocks at once.
    private static final ThreadLocal<Boolean> SYNCING = ThreadLocal.withInitial(() -> false);

    private static boolean beginSync() {
        if (Boolean.TRUE.equals(SYNCING.get())) return false;
        SYNCING.set(true);
        return true;
    }

    private static void endSync(boolean started) {
        if (started) SYNCING.set(false);
    }

    private static boolean isSyncing() {
        return Boolean.TRUE.equals(SYNCING.get());
    }

    private enum ShapeKey {
        CLOSED_FRAME,

        OPEN_LOWER_SINGLE_LH,
        OPEN_LOWER_SINGLE_RH,

        OPEN_UPPER_SINGLE_LH,
        OPEN_UPPER_SINGLE_RH,

        OPEN_LOWER_MULTI_LH,
        OPEN_LOWER_MULTI_RH,

        OPEN_UPPER_MULTI_LH,
        OPEN_UPPER_MULTI_MID,
        OPEN_UPPER_MULTI_RH,

        SILL,
        MOVING_RAIL_LH,
        MOVING_RAIL_RH,
        CORNER_POST,
        CORNER_FANLIGHT
    }

    private static final EnumMap<ShapeKey, VoxelShape[]> SHAPES = new EnumMap<>(ShapeKey.class);
    private static final VoxelShape[] OPEN_CORNER_SHAPES = new VoxelShape[32];
    private static final VoxelShape[] SASH_SHAPES = new VoxelShape[8 * 2 * 4 * 3];
    private static final VoxelShape[] FRAMES = new VoxelShape[3 * 4];

    static {
        register(ShapeKey.CLOSED_FRAME, Shapes.box(0, 0, 0, 1, 1, FRAME_DEPTH));

        register(ShapeKey.OPEN_LOWER_SINGLE_LH, makeOpenLowerSingleLhShape());
        register(ShapeKey.OPEN_LOWER_SINGLE_RH, makeOpenLowerSingleRhShape());

        register(ShapeKey.OPEN_UPPER_SINGLE_LH, makeOpenUpperSingleLhShape());
        register(ShapeKey.OPEN_UPPER_SINGLE_RH, makeOpenUpperSingleRhShape());

        register(ShapeKey.OPEN_LOWER_MULTI_LH, makeOpenLowerMultiLhShape());
        register(ShapeKey.OPEN_LOWER_MULTI_RH, makeOpenLowerMultiRhShape());

        register(ShapeKey.OPEN_UPPER_MULTI_LH, makeOpenUpperMultiLhShape());
        register(ShapeKey.OPEN_UPPER_MULTI_MID, makeOpenUpperMultiMidShape());
        register(ShapeKey.OPEN_UPPER_MULTI_RH, makeOpenUpperMultiRhShape());

        register(ShapeKey.SILL, Shapes.box(0, 0, 0, 1, 1 / 32.0, FRAME_DEPTH));
        register(ShapeKey.MOVING_RAIL_LH, Shapes.box(13.032 / 16, 0, 1 / 16.0, 15.968 / 16, 1.5 / 16, 15 / 16.0));
        register(ShapeKey.MOVING_RAIL_RH, Shapes.box(.048 / 16, 0, 1 / 16.0, 2.952 / 16, 1.5 / 16, 15 / 16.0));
        prepareShapes();
        register(ShapeKey.CORNER_POST, Shapes.box(0, 0, 0, FRAME_DEPTH, 1, FRAME_DEPTH));
        VoxelShape fanlight = Shapes.box(0, 4.846 / 16, 0, 1, 1, FRAME_DEPTH);
        register(ShapeKey.CORNER_FANLIGHT, fanlight);
        for (boolean upper : new boolean[]{false, true}) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (Corner corner : new Corner[]{Corner.LEFT, Corner.RIGHT}) {
                    for (boolean sill : new boolean[]{false, true}) {
                        OPEN_CORNER_SHAPES[openCornerShapeIndex(upper, facing, corner, sill)] =
                                makeOpenCornerShape(upper, facing, corner, sill);
                    }
                }
            }
        }
    }

    private static void register(ShapeKey key, VoxelShape northShape) {
        VoxelShape[] byFacing = new VoxelShape[4];
        byFacing[0] = northShape;
        byFacing[1] = rotateYClockwise(byFacing[0]);
        byFacing[2] = rotateYClockwise(byFacing[1]);
        byFacing[3] = rotateYClockwise(byFacing[2]);
        SHAPES.put(key, byFacing);
    }

    private static VoxelShape rotateYClockwise(VoxelShape shape) {
        final VoxelShape[] acc = new VoxelShape[]{ Shapes.empty() };
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            // 90° clockwise around Y: (x,z) -> (1 - z, x)
            double nMinX = 1.0 - maxZ;
            double nMaxX = 1.0 - minZ;
            double nMinZ = minX;
            double nMaxZ = maxX;
            acc[0] = Shapes.joinUnoptimized(acc[0], Shapes.box(nMinX, minY, nMinZ, nMaxX, maxY, nMaxZ), BooleanOp.OR);
        });
        return acc[0];
    }

    private static int facingIndex(Direction facing) {
        return switch (facing) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    // The old piece x sill combinations are shared layouts, never saved block properties.
    public record Layout(Piece piece, boolean bottom) {
        public int code() { return 1 + piece.ordinal() * 2 + (bottom ? 1 : 0); }
    }

    private static final Layout[] LAYOUTS = new Layout[16];
    private static final ThreadLocal<BlockPos.MutableBlockPos> PROBE = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    static {
        for (Piece piece : Piece.values()) {
            LAYOUTS[2 * piece.ordinal()] = new Layout(piece, false);
            LAYOUTS[2 * piece.ordinal() + 1] = new Layout(piece, true);
        }
    }

    public static Layout layout(Piece piece, boolean bottom) {
        return LAYOUTS[2 * piece.ordinal() + (bottom ? 1 : 0)];
    }

    public static Layout layout(BlockState state, BlockGetter world, BlockPos pos) {
        return resolve(state, world, pos, true);
    }

    public static Layout renderLayout(BlockState state, BlockGetter world, BlockPos pos) {
        // Straight closed windows always have a single-width head, regardless of the run.
        return resolve(state, world, pos, state.getValue(OPEN) || state.getValue(CORNER) != Corner.NONE);
    }

    private static Layout resolve(BlockState state, BlockGetter world, BlockPos pos, boolean sides) {
        if (world == null || pos == null) return layout(Piece.UPPER_SINGLE, true);
        ClusterManualLockState locks = null;
        if (world instanceof ServerLevel server) {
            if (server.getServer() != null && !server.getServer().isSameThread())
                return layout(Piece.UPPER_SINGLE, true);
            locks = ClusterManualLockState.get(server);
        }
        int manual = manualLayout(locks, world, pos);
        if (manual > 0 && manual <= LAYOUTS.length) return LAYOUTS[manual - 1];
        Block block = state.getBlock();
        Direction face = state.getValue(FACING);
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        var probe = PROBE.get();
        boolean top = !connected(world, probe.set(x, y + 1, z), block, face, locks, manual);
        boolean bottom = !connected(world, probe.set(x, y - 1, z), block, face, locks, manual);
        if (!sides) return layout(top ? Piece.UPPER_SINGLE : Piece.LOWER_SINGLE, bottom);
        Direction right = face.getClockWise();
        int dx = right.getStepX(), dz = right.getStepZ();
        boolean left = connected(world, probe.set(x - dx, y, z - dz), block, face, locks, manual);
        boolean next = connected(world, probe.set(x + dx, y, z + dz), block, face, locks, manual);
        return layout(rowPiece(top, left, next), bottom);
    }

    private static int manualLayout(ClusterManualLockState locks, BlockGetter world, BlockPos pos) {
        return locks != null ? locks.georgianLayout(pos) : AuthoredBlockSettings.windowLayout(world, pos);
    }

    private static boolean connected(BlockGetter view, BlockPos pos, Block block, Direction face,
                                     ClusterManualLockState locks, int manual) {
        BlockState neighbour;
        if (view instanceof ServerLevel server && server.getServer() != null) {
            // Collision queries at chunk edges must never load a neighbour.
            var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return false;
            neighbour = chunk.getBlockState(pos);
        } else {
            neighbour = view.getBlockState(pos);
        }
        return neighbour.is(block) && occupiesFacing(neighbour, face)
                && (manualLayout(locks, view, pos) == 0) == (manual == 0);
    }

    public WindowFrenchGeorgianBlock(Properties settings) {
        super(settings.dynamicShape());
        this.registerDefaultState(this.getStateDefinition().any()
                .setValue(FACING, Direction.NORTH)
                .setValue(OPEN, false)
                .setValue(HINGE, DoorHingeSide.LEFT)
                .setValue(SILL_SIDE, SillSide.OUTWARD)
                .setValue(GLASS, WindowArchBlock.Glass.NORMAL)
                .setValue(CORNER, Corner.NONE)
        );
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OPEN, HINGE, SILL_SIDE, GLASS, CORNER);
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        return ctx.getItemInHand().is(asItem()) && placementCorner(state, ctx) != Corner.NONE;
    }

    private static Corner placementCorner(BlockState state, BlockPlaceContext ctx) {
        if (state.getValue(CORNER) != Corner.NONE) return Corner.NONE;
        Corner corner = Corner.forPlacement(state.getValue(FACING),
                primaryPiece(state, layout(state, ctx.getLevel(), ctx.getClickedPos())),
                ctx.getHorizontalDirection().getOpposite(), ctx.getClickedFace(),
                ctx.replacingClickedOnBlock(), ctx.isSecondaryUseActive());
        if (corner == Corner.NONE) return corner;
        // Every column now uses a single-width piece, so the actual run end
        // replaces the old wide-piece name as the corner attachment boundary.
        BlockState neighbour = ctx.getLevel().getBlockState(ctx.getClickedPos()
                .relative(corner.secondaryFacing(state.getValue(FACING))));
        return neighbour.is(state.getBlock()) && occupiesFacing(neighbour, state.getValue(FACING))
                ? Corner.NONE : corner;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState existing = world.getBlockState(pos);
        if (existing.is(this)) {
            Corner corner = placementCorner(existing, ctx);
            return corner == Corner.NONE ? null : existing.setValue(CORNER, corner);
        }

        Direction clickedSide = ctx.getClickedFace();
        BlockState clicked = world.getBlockState(pos.relative(clickedSide.getOpposite()));
        Direction facing = clickedSide.getAxis().isHorizontal()
                ? clickedSide : ctx.getHorizontalDirection().getOpposite();
        Direction layerFace = StackableLayer.singleVerticalFace(clicked);
        if (layerFace != null && clickedSide.getAxis() != layerFace.getAxis()
                && clicked.getValue(LayerVerticalBlock.LAYERS) * 2 == FRAME_DEPTH_PIXELS) {
            facing = layerFace;
        }
        boolean open = world.hasNeighborSignal(pos);
        DoorHingeSide hinge = getDoorLikeHinge(ctx, facing);
        BlockState inherit = null;
        if (clicked.is(this)) {
            Direction connected = facingForPlacement(clicked, clickedSide, facing);
            if (connected != null) {
                facing = connected;
                inherit = clicked;
            }
        }
        if (inherit == null) {
            for (Direction d : Direction.values()) {
                BlockState neighbour = world.getBlockState(pos.relative(d));
                if (!neighbour.is(this)) continue;
                Direction connected = facingForPlacement(neighbour, d.getOpposite(), facing);
                // Nearby windows must not turn a new perpendicular run back into the old plane.
                if (connected != null && connected.getAxis() == facing.getAxis()) {
                    facing = connected;
                    inherit = neighbour;
                    break;
                }
            }
        }
        if (inherit != null) {
            hinge = inherit.getValue(HINGE);
            open = inherit.getValue(OPEN);
        }
        return defaultBlockState().setValue(FACING, facing).setValue(OPEN, open).setValue(HINGE, hinge)
                .setValue(SILL_SIDE, inherit == null ? SillSide.OUTWARD : inherit.getValue(SILL_SIDE))
                .setValue(GLASS, inherit == null ? WindowArchBlock.Glass.NORMAL : inherit.getValue(GLASS));
    }

    private static Direction facingForPlacement(BlockState neighbour, Direction offset, Direction preferred) {
        Direction primary = neighbour.getValue(FACING);
        Direction secondary = secondaryFacing(neighbour);
        if (offset.getAxis() == Direction.Axis.Y) {
            return secondary != null && secondary.getAxis() == preferred.getAxis() ? secondary : primary;
        }
        if (offset.getAxis() != primary.getAxis()) return primary;
        if (secondary != null && offset.getAxis() != secondary.getAxis()) return secondary;
        return null;
    }


    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (world.isClientSide()) return;

        clearManualLock(world, pos);
        if (state.getValue(CORNER) != Corner.NONE) {
            syncSettings(world, pos, state.getValue(OPEN), state.getValue(GLASS), state.getValue(SILL_SIDE));
        } else if (differentColumnSettings(world, pos.below(), state)
                || differentColumnSettings(world, pos.above(), state)) {
            // Extending a run normally inherits its settings. Only reconciling
            // two different columns requires a walk, never a routine row change.
            recalcCluster(world, pos);
        }
    }

    private boolean differentColumnSettings(Level world, BlockPos pos, BlockState state) {
        BlockState neighbour = ClusterRecalcSafety.getBlockState(world, pos);
        return neighbour.is(this) && occupiesFacing(neighbour, state.getValue(FACING))
                && (neighbour.getValue(OPEN) != state.getValue(OPEN) || neighbour.getValue(GLASS) != state.getValue(GLASS)
                || neighbour.getValue(HINGE) != state.getValue(HINGE));
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, world, pos, newState, moved);
        if (world.isClientSide()) return;

        if (!state.is(newState.getBlock())) clearManualLock(world, pos);
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world.isClientSide()) return;

        // Placement is handled in onPlaced(); this hook is mainly for single-block state edits (e.g. debug stick).
        if (!oldState.is(this)) return;
        if (isSyncing()) return;

        boolean openChanged = state.getValue(OPEN) != oldState.getValue(OPEN);
        boolean glassChanged = state.getValue(GLASS) != oldState.getValue(GLASS);
        boolean sillSideChanged = state.getValue(SILL_SIDE) != oldState.getValue(SILL_SIDE);
        if (openChanged || glassChanged || sillSideChanged) {
            syncSettings(world, pos, openChanged ? state.getValue(OPEN) : null,
                    glassChanged ? state.getValue(GLASS) : null, sillSideChanged ? state.getValue(SILL_SIDE) : null);
        }
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                              Player player, InteractionHand hand, BlockHitResult hit) {

        ItemStack held = player.getItemInHand(hand);

        if (held.is(Items.DEBUG_STICK)) {
            // Let vanilla handle visible property selection and cycling, without opening the window.
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // Let BlockItem handle targeting, replacement, collision, sound and item consumption.
        // In particular, a top click must offset upward before considering a corner merge.
        if (!OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis() == Direction.Axis.Y) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // ---- Normal side-click open/close toggle ----
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;

        boolean newOpen = !state.getValue(OPEN);
        if (!(player instanceof ServerPlayer server)
                || !OptionPolicy.apply(server, pos, state, state.setValue(OPEN, newOpen))) return ItemInteractionResult.FAIL;

        world.playSound(
                null,
                pos,
                newOpen ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE,
                SoundSource.BLOCKS,
                1.0f,
                1.0f
        );
        world.gameEvent(player, newOpen ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);

        return ItemInteractionResult.CONSUME;
    }


    @Override
    public void neighborChanged(BlockState state, Level world, BlockPos pos,
                               Block block, BlockPos fromPos, boolean notify) {
        if (world.isClientSide()) return;

        // Preserve player-toggled open state when unpowered; redstone only forces opening.
        if (world.hasNeighborSignal(pos) && !state.getValue(OPEN)) {
            syncSettings(world, pos, true, null, null);
        }
    }

    @Override
    public void playerDestroy(Level world, Player player, BlockPos pos, BlockState state,
                           BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(world, player, pos, state, blockEntity, tool);
        if (!world.isClientSide && !player.getAbilities().instabuild && state.getValue(CORNER) != Corner.NONE) {
            Block.popResource(world, pos, new ItemStack(this));
        }
    }

    /** Manual locks freeze geometry but still share the opening, glass and sill controls. */
    private void syncSettings(Level world, BlockPos anchor, Boolean open, WindowArchBlock.Glass glass, SillSide side) {
        boolean started = beginSync();
        try {
            Set<BlockPos> component = collectConnectedComponent(world, anchor);
            if (ClusterRecalcSafety.unsafeResult(component) != null) return;
            for (BlockPos pos : component) {
                BlockState before = world.getBlockState(pos);
                if (!before.is(this)) continue;
                BlockState after = before;
                if (open != null) after = after.setValue(OPEN, open);
                if (glass != null) after = after.setValue(GLASS, glass);
                if (side != null) after = after.setValue(SILL_SIDE, side);
                if (before != after) world.setBlock(pos, after,
                        open != null ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS);
            }
        } finally {
            endSync(started);
        }
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
        return getWindowShape(state, world, pos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        VoxelShape shape = getWindowShape(state, world, pos);
        // A completely empty centre sash still provides its original selection plane for closing the window.
        return shape.isEmpty() ? getOcclusionShape(state, world, pos) : shape;
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return FRAMES[state.getValue(CORNER).ordinal() * 4 + facingIndex(state.getValue(FACING))];
    }

    private VoxelShape getWindowShape(BlockState state, BlockGetter world, BlockPos pos) {
        // The closed sill and bottom rail lie entirely inside the frame.
        if (!state.getValue(OPEN)) return getOcclusionShape(state, world, pos);
        Corner corner = state.getValue(CORNER);
        Layout row = resolve(state, world, pos, corner == Corner.NONE);
        Direction facing = state.getValue(FACING);
        boolean sill = hasSill(state, row);
        if (corner != Corner.NONE) {
            boolean upper = row.piece().single() == Piece.UPPER_SINGLE;
            return OPEN_CORNER_SHAPES[openCornerShapeIndex(upper, facing, corner, sill)];
        }
        int index = shapeIndex(row.piece(), state.getValue(HINGE), facing, row.bottom(), sill);
        return SASH_SHAPES[index];
    }

    private static int shapeIndex(Piece piece, DoorHingeSide hinge, Direction face, boolean bottom, boolean sill) {
        return ((piece.ordinal() * 2 + hinge.ordinal()) * 4 + facingIndex(face)) * 3
                + (sill ? 2 : bottom ? 1 : 0);
    }

    private static void prepareShapes() {
        for (Direction face : Direction.Plane.HORIZONTAL) {
            int f = facingIndex(face);
            var frame = SHAPES.get(ShapeKey.CLOSED_FRAME)[f];
            for (Corner turn : Corner.values()) {
                Direction other = turn.secondaryFacing(face);
                FRAMES[turn.ordinal() * 4 + f] = other == null ? frame : Shapes.or(frame,
                        SHAPES.get(ShapeKey.CLOSED_FRAME)[facingIndex(other)]);
            }
            for (Piece piece : Piece.values()) {
                for (DoorHingeSide hinge : DoorHingeSide.values()) {
                    ShapeKey key = shapeKeyForState(piece, hinge);
                    ShapeKey rail = switch (piece) {
                        case UPPER_SINGLE, LOWER_SINGLE -> hinge == DoorHingeSide.LEFT
                                ? ShapeKey.MOVING_RAIL_LH : ShapeKey.MOVING_RAIL_RH;
                        case UPPER_MULTI_LH, LOWER_MULTI_LH -> ShapeKey.MOVING_RAIL_LH;
                        case UPPER_MULTI_RH, LOWER_MULTI_RH -> ShapeKey.MOVING_RAIL_RH;
                        default -> null;
                    };
                    VoxelShape base = key == null ? Shapes.empty() : SHAPES.get(key)[f];
                    int index = shapeIndex(piece, hinge, face, false, false);
                    SASH_SHAPES[index] = base;
                    SASH_SHAPES[index + 1] = rail == null ? base : Shapes.or(base, SHAPES.get(rail)[f]);
                    SASH_SHAPES[index + 2] = Shapes.or(SASH_SHAPES[index + 1], SHAPES.get(ShapeKey.SILL)[f]);
                }
            }
        }
    }

    public static boolean hasSill(BlockState state, Layout row) {
        return row.bottom() && state.getValue(SILL_SIDE) != SillSide.NONE;
    }

    private static int openCornerShapeIndex(boolean upper, Direction facing, Corner corner, boolean sill) {
        return (((upper ? 4 : 0) + facingIndex(facing)) * 2 + (corner == Corner.RIGHT ? 1 : 0)) * 2
                + (sill ? 1 : 0);
    }

    private static VoxelShape makeOpenCornerShape(boolean upper, Direction facing, Corner corner, boolean sill) {
        Direction secondary = corner.secondaryFacing(facing);
        Direction postFacing = corner == Corner.RIGHT ? facing.getClockWise() : facing;
        VoxelShape shape = SHAPES.get(ShapeKey.CORNER_POST)[facingIndex(postFacing)];
        if (upper) {
            VoxelShape[] fanlights = SHAPES.get(ShapeKey.CORNER_FANLIGHT);
            shape = Shapes.joinUnoptimized(shape, fanlights[facingIndex(facing)], BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, fanlights[facingIndex(secondary)], BooleanOp.OR);
        }
        if (sill) {
            VoxelShape[] sills = SHAPES.get(ShapeKey.SILL);
            shape = Shapes.joinUnoptimized(shape, sills[facingIndex(facing)], BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, sills[facingIndex(secondary)], BooleanOp.OR);
        }
        return shape;
    }

    private static ShapeKey shapeKeyForState(Piece piece, DoorHingeSide hinge) {
        return switch (piece) {
            case UPPER_SINGLE -> (hinge == DoorHingeSide.LEFT) ? ShapeKey.OPEN_UPPER_SINGLE_LH : ShapeKey.OPEN_UPPER_SINGLE_RH;
            case LOWER_SINGLE -> (hinge == DoorHingeSide.LEFT) ? ShapeKey.OPEN_LOWER_SINGLE_LH : ShapeKey.OPEN_LOWER_SINGLE_RH;

            case UPPER_MULTI_LH -> ShapeKey.OPEN_UPPER_MULTI_LH;
            case UPPER_MULTI_MID -> ShapeKey.OPEN_UPPER_MULTI_MID;
            case UPPER_MULTI_RH -> ShapeKey.OPEN_UPPER_MULTI_RH;

            case LOWER_MULTI_LH -> ShapeKey.OPEN_LOWER_MULTI_LH;
            case LOWER_MULTI_RH -> ShapeKey.OPEN_LOWER_MULTI_RH;

            case LOWER_MULTI_MID -> null; // opening (empty) unless SILL adds geometry
        };
    }

    private void applyColumnSettings(Level world, Set<BlockPos> component, Direction facing) {
        for (BlockPos bottomPos : component) {
            if (component.contains(bottomPos.below())) continue;
            BlockState bottom = world.getBlockState(bottomPos);
            for (BlockPos pos = bottomPos.above(); component.contains(pos); pos = pos.above()) {
                BlockState state = world.getBlockState(pos);
                BlockState next = state.setValue(OPEN, bottom.getValue(OPEN)).setValue(GLASS, bottom.getValue(GLASS));
                if (facing == state.getValue(FACING)) next = next.setValue(HINGE, bottom.getValue(HINGE));
                if (next != state) world.setBlock(pos, next, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
        }
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Direction facing = seedState.getValue(FACING);
        Direction secondary = secondaryFacing(seedState);
        boolean locked = isManualLocked(world, seed);
        Set<BlockPos> primary = collectPlaneComponentWithLock(world, seed, facing, locked);
        Set<BlockPos> other = secondary == null ? Set.of()
                : collectPlaneComponentWithLock(world, seed, secondary, locked);
        Set<BlockPos> component = primary;
        if (!other.isEmpty()) {
            component = new HashSet<>(primary);
            component.addAll(other);
        }
        if (component.isEmpty()) return ClusterRecalcResult.none();
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) return unsafe;
        if (!locked) {
            boolean started = beginSync();
            try {
                applyColumnSettings(world, primary, facing);
                if (secondary != null) applyColumnSettings(world, other, secondary);
            } finally {
                endSync(started);
            }
        }
        return new ClusterRecalcResult(component, !locked);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction facing = state.getValue(FACING);
        DoorHingeSide hinge = state.getValue(HINGE);
        Corner corner = state.getValue(CORNER);

        if (mirrorSwapsLeftRight(facing, mirror)) {
            hinge = hinge == DoorHingeSide.LEFT ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT;
            corner = corner == Corner.LEFT ? Corner.RIGHT : corner == Corner.RIGHT ? Corner.LEFT : Corner.NONE;
        }

        return rotate(state, mirror.getRotation(facing))
                .setValue(HINGE, hinge)
                .setValue(CORNER, corner);
    }

    private static Piece rowPiece(boolean top, boolean left, boolean right) {
        if (!left && !right) return top ? Piece.UPPER_SINGLE : Piece.LOWER_SINGLE;
        if (!left) return top ? Piece.UPPER_MULTI_RH : Piece.LOWER_MULTI_RH;
        if (!right) return top ? Piece.UPPER_MULTI_LH : Piece.LOWER_MULTI_LH;
        return top ? Piece.UPPER_MULTI_MID : Piece.LOWER_MULTI_MID;
    }

    

    private Set<BlockPos> collectConnectedComponent(Level world, BlockPos start) {
        Set<BlockPos> out = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        if (!ClusterRecalcSafety.getBlockState(world, start).is(this)
                || !ClusterRecalcSafety.claim(start)) return out;
        out.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove();
            BlockState state = ClusterRecalcSafety.getBlockState(world, pos);
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (out.contains(next)) continue;
                BlockState neighbour = ClusterRecalcSafety.getBlockState(world, next);
                if (!neighbour.is(this)) continue;
                boolean joined = false;
                for (Direction facing : facings(state)) {
                    if ((side.getAxis() == Direction.Axis.Y || side.getAxis() != facing.getAxis())
                            && occupiesFacing(neighbour, facing)) {
                        joined = true;
                        break;
                    }
                }
                if (!joined) continue;
                if (!ClusterRecalcSafety.claim(next)) return out;
                out.add(next);
                queue.add(next);
            }
        }
        return out;
    }

    private Set<BlockPos> collectPlaneComponentWithLock(Level world, BlockPos start, Direction facing, boolean locked) {
        Set<BlockPos> out = new HashSet<>();
        Queue<BlockPos> q = new ArrayDeque<>();

        BlockState startState = ClusterRecalcSafety.getBlockState(world, start);
        if (!startState.is(this)) return out;
        if (!occupiesFacing(startState, facing)) return out;
        if (isManualLocked(world, start) != locked) return out;

        if (!ClusterRecalcSafety.claim(start)) return out;
        out.add(start);
        q.add(start);

        while (!q.isEmpty()) {
            BlockPos p = q.remove();
            for (BlockPos n : planeNeighbours(p, facing)) {
                if (out.contains(n)) continue;

                BlockState ns = ClusterRecalcSafety.getBlockState(world, n);
                if (!ns.is(this)) continue;
                if (!occupiesFacing(ns, facing)) continue;
                if (isManualLocked(world, n) != locked) continue;

                if (!ClusterRecalcSafety.claim(n)) return out;
                out.add(n);
                q.add(n);
            }
        }
        return out;
    }

    private static boolean isManualLocked(Level world, BlockPos pos) {
        return ClusterManualLockState.isLocked(world, MANUAL_LOCK_SCOPE, pos);
    }

    private static void clearManualLock(Level world, BlockPos pos) {
        if (ClusterManualLockState.isPreservedForSwap(pos)) {
            return;
        }
        ClusterManualLockState.clear(world, MANUAL_LOCK_SCOPE, pos);
    }
    private static Set<BlockPos> planeNeighbours(BlockPos pos, Direction facing) {
        Direction right = facing.getClockWise();
        Direction left = facing.getCounterClockWise();
        return Set.of(
                pos.above(),
                pos.below(),
                pos.relative(left),
                pos.relative(right)
        );
    }

    public static Direction secondaryFacing(BlockState state) {
        return state.getValue(CORNER).secondaryFacing(state.getValue(FACING));
    }

    public static Piece cornerPiece(BlockState state, Layout layout) {
        return state.getValue(CORNER).pieceFor(layout.piece(), state.getValue(OPEN));
    }

    /** Closed tops stay one wide; open pieces retain the cluster's outer-edge placement. */
    public static Piece primaryPiece(BlockState state, Layout layout) {
        Piece saved = layout.piece();
        return state.getValue(CORNER) == Corner.NONE && !state.getValue(OPEN) ? saved.single() : saved;
    }

    private static List<Direction> facings(BlockState state) {
        Direction secondary = secondaryFacing(state);
        return secondary == null ? List.of(state.getValue(FACING)) : List.of(state.getValue(FACING), secondary);
    }

    private static boolean occupiesFacing(BlockState state, Direction facing) {
        return state.getValue(FACING) == facing || secondaryFacing(state) == facing;
    }

    private static boolean mirrorSwapsLeftRight(Direction facing, Mirror mirror) {
        return mirror != Mirror.NONE;
    }

    public static int mirroredLayoutCode(int code) {
        Layout row = LAYOUTS[code - 1];
        return layout(swapLeftRight(row.piece()), row.bottom()).code();
    }

    private static Piece swapLeftRight(Piece piece) {
        return switch (piece) {
            case UPPER_MULTI_LH -> Piece.UPPER_MULTI_RH;
            case UPPER_MULTI_RH -> Piece.UPPER_MULTI_LH;
            case LOWER_MULTI_LH -> Piece.LOWER_MULTI_RH;
            case LOWER_MULTI_RH -> Piece.LOWER_MULTI_LH;
            default -> piece;
        };
    }

    private DoorHingeSide getDoorLikeHinge(BlockPlaceContext ctx, Direction facing) {
        Level world = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();

        Direction left = facing.getCounterClockWise();
        Direction right = facing.getClockWise();

        BlockPos leftPos = pos.relative(left);
        BlockPos rightPos = pos.relative(right);

        BlockState leftState = world.getBlockState(leftPos);
        BlockState rightState = world.getBlockState(rightPos);

        BlockPos leftUp = leftPos.above();
        BlockPos rightUp = rightPos.above();

        BlockState leftUpState = world.getBlockState(leftUp);
        BlockState rightUpState = world.getBlockState(rightUp);

        int score = 0;
        if (leftState.isSolidRender(world, leftPos)) score--;
        if (leftUpState.isSolidRender(world, leftUp)) score--;
        if (rightState.isSolidRender(world, rightPos)) score++;
        if (rightUpState.isSolidRender(world, rightUp)) score++;

        boolean leftSame = leftState.is(this) && leftState.getValue(FACING) == facing;
        boolean rightSame = rightState.is(this) && rightState.getValue(FACING) == facing;

        if (leftSame && !rightSame) return DoorHingeSide.RIGHT;
        if (rightSame && !leftSame) return DoorHingeSide.LEFT;

        if (score > 0) return DoorHingeSide.LEFT;
        if (score < 0) return DoorHingeSide.RIGHT;

        Vec3 hit = ctx.getClickLocation();
        double hitX = hit.x - pos.getX();
        double hitZ = hit.z - pos.getZ();

        boolean clickedLeft = switch (facing) {
            case NORTH -> hitX < 0.5;
            case SOUTH -> hitX > 0.5;
            case WEST -> hitZ > 0.5;
            case EAST -> hitZ < 0.5;
            default -> true;
        };

        return clickedLeft ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT;
    }

    public enum Piece implements StringRepresentable {
        UPPER_SINGLE("upper_single"),
        LOWER_SINGLE("lower_single"),
        UPPER_MULTI_LH("upper_multi_lh"),
        UPPER_MULTI_MID("upper_multi_mid"),
        UPPER_MULTI_RH("upper_multi_rh"),
        LOWER_MULTI_LH("lower_multi_lh"),
        LOWER_MULTI_MID("lower_multi_mid"),
        LOWER_MULTI_RH("lower_multi_rh");
        private final String id;
        Piece(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }

        public Piece single() {
            return switch (this) {
                case UPPER_SINGLE, UPPER_MULTI_LH, UPPER_MULTI_MID, UPPER_MULTI_RH -> UPPER_SINGLE;
                case LOWER_SINGLE, LOWER_MULTI_LH, LOWER_MULTI_MID, LOWER_MULTI_RH -> LOWER_SINGLE;
            };
        }
    }

    public enum Corner implements StringRepresentable {
        NONE("none"), LEFT("left"), RIGHT("right");

        private final String id;

        Corner(String id) { this.id = id; }

        @Override public String getSerializedName() { return id; }

        public Direction secondaryFacing(Direction primary) {
            return switch (this) {
                case LEFT -> primary.getCounterClockWise();
                case RIGHT -> primary.getClockWise();
                case NONE -> null;
            };
        }

        public static Corner forPlacement(Direction primary, Piece piece, Direction playerFacing,
                                          Direction clickedSide, boolean directClick, boolean sneaking) {
            // Direct top/bottom clicks extend the column. Sneaking explicitly extends sideways.
            if (directClick && (clickedSide.getAxis() == Direction.Axis.Y || sneaking)) return NONE;
            Direction requested = !directClick && clickedSide.getAxis().isHorizontal()
                    ? clickedSide : playerFacing;
            if (requested.getAxis() == primary.getAxis()) return NONE;
            Corner corner = requested == primary.getClockWise() ? RIGHT : LEFT;
            return corner.accepts(piece) ? corner : NONE;
        }

        public boolean accepts(Piece primaryPiece) {
            return switch (primaryPiece) {
                case UPPER_SINGLE, LOWER_SINGLE -> true;
                case UPPER_MULTI_LH, LOWER_MULTI_LH -> this == RIGHT;
                case UPPER_MULTI_RH, LOWER_MULTI_RH -> this == LEFT;
                default -> false;
            };
        }

        public Piece pieceFor(Piece primaryPiece, boolean open) {
            boolean upper = switch (primaryPiece) {
                case UPPER_SINGLE, UPPER_MULTI_LH, UPPER_MULTI_MID, UPPER_MULTI_RH -> true;
                default -> false;
            };
            Piece endPiece = this == LEFT
                    ? (upper ? Piece.UPPER_MULTI_LH : Piece.LOWER_MULTI_LH)
                    : (upper ? Piece.UPPER_MULTI_RH : Piece.LOWER_MULTI_RH);
            // Open wings hinge away from the inside corner.
            if (!open) return endPiece;
            return switch (endPiece) {
                case UPPER_MULTI_LH -> Piece.UPPER_MULTI_RH;
                case UPPER_MULTI_RH -> Piece.UPPER_MULTI_LH;
                case LOWER_MULTI_LH -> Piece.LOWER_MULTI_RH;
                case LOWER_MULTI_RH -> Piece.LOWER_MULTI_LH;
                default -> endPiece;
            };
        }
    }

    private static VoxelShape makeOpenLowerSingleLhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 0.03125, 1, FRAME_DEPTH), BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0.875, 0, 0, 0.9999999999999999, 1, 1), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenLowerSingleRhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 0.12499999999999989, 0.96875, 1), BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0.96875, 0, 0, 1, 1, FRAME_DEPTH), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenUpperSingleLhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0.8753747009594354, 0, 0.125, 1.0003747009594353, 0.5, 1), BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 1, 1, FRAME_DEPTH), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenUpperSingleRhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 1, 1, FRAME_DEPTH), BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0003747009594353701, 0, 0.125, 0.12537470095943526, 0.5, 1), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenLowerMultiLhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0.875, 0, 0, 0.9999999999999999, 1, 1), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenLowerMultiRhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 0.125, 1, 1), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenUpperMultiLhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 1, 1, FRAME_DEPTH), BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0.8753747009594354, 0, 0, 1.0003747009594353, 0.5, 1), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenUpperMultiMidShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.46875, 0, 1, 1, FRAME_DEPTH), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeOpenUpperMultiRhShape() {
        VoxelShape shape = Shapes.empty();
            shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0, 0, 1, 1, FRAME_DEPTH), BooleanOp.OR);
            shape = Shapes.joinUnoptimized(shape, Shapes.box(-0.0003747009594353701, 0, 0, 0.12462529904056463, 0.5, 1), BooleanOp.OR);
        return shape;
    }


    public boolean applyOptions(ServerPlayer player, BlockPos pos, BlockState desired) {
        var world = player.serverLevel();
        if (!OptionPolicy.editable(player, collectConnectedComponent(world, pos))) return false;
        syncSettings(world, pos, desired.getValue(OPEN), desired.getValue(GLASS), desired.getValue(SILL_SIDE));
        return true;
    }
}
