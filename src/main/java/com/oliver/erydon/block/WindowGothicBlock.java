package com.oliver.erydon.block;

import com.oliver.erydon.block.CasementWindowBlock.Style;
import com.oliver.erydon.block.WindowFrenchGeorgianBlock.SillSide;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** One fixed tracery head per column. Neighbours choose all pieces without saved layout states. */
public class WindowGothicBlock extends Block implements ClusterRebuildableBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Join> JOIN = EnumProperty.create("join", Join.class);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<WindowArchBlock.Glass> GLASS = WindowArchBlock.GLASS;
    public static final EnumProperty<SillSide> SILL_SIDE = WindowFrenchGeorgianBlock.SILL_SIDE;

    public enum Join implements StringRepresentable {
        HINGE_LEFT("hinge_left"), HINGE_RIGHT("hinge_right"),
        CORNER_LEFT("corner_left"), CORNER_RIGHT("corner_right");

        private final String name;
        Join(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }

        private Join mirrored() {
            return switch (this) {
                case HINGE_LEFT -> HINGE_RIGHT;
                case HINGE_RIGHT -> HINGE_LEFT;
                case CORNER_LEFT -> CORNER_RIGHT;
                case CORNER_RIGHT -> CORNER_LEFT;
            };
        }
    }

    public enum Wing { NONE, LH, RH }
    /** single distinguishes the extra opposite jamb of an isolated moving leaf. */
    public record Layout(boolean top, boolean bottom, boolean single, Wing wing, Wing topRail) {}

    // No persisted piece/sill flags and no per-position cache. The furthest read is
    // one block down and one across, inside the normal section rebuild neighbourhood.
    private static final Layout[] LAYOUTS = new Layout[24];
    private static final ThreadLocal<BlockPos.MutableBlockPos> PROBE = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final Direction[] SIDES = Direction.values();
    private static final ThreadLocal<Boolean> SYNCING = ThreadLocal.withInitial(() -> false);

    static {
        for (int mask = 0; mask < 8; mask++) {
            boolean top = (mask & 1) != 0;
            for (Wing wing : Wing.values()) {
                LAYOUTS[mask * 3 + wing.ordinal()] = new Layout(top, (mask & 2) != 0, (mask & 4) != 0,
                        top ? Wing.NONE : wing, top ? wing : Wing.NONE);
            }
        }
    }

    public WindowGothicBlock(Properties settings) {
        super(settings);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(JOIN, Join.HINGE_LEFT)
                .setValue(OPEN, false).setValue(GLASS, WindowArchBlock.Glass.NORMAL).setValue(SILL_SIDE, SillSide.OUTWARD));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, JOIN, OPEN, GLASS, SILL_SIDE);
    }

    public static Direction secondaryFacing(BlockState state) {
        return switch (state.getValue(JOIN)) {
            case CORNER_LEFT -> state.getValue(FACING).getCounterClockWise();
            case CORNER_RIGHT -> state.getValue(FACING).getClockWise();
            default -> null;
        };
    }

    public static Direction postFacing(BlockState state) {
        return state.getValue(JOIN) == Join.CORNER_RIGHT ? secondaryFacing(state) : state.getValue(FACING);
    }

    private static boolean occupies(BlockState state, Direction face) {
        return state.getValue(FACING) == face || secondaryFacing(state) == face;
    }

    // Chunk meshing supplies its own snapshot. A live collision query must never
    // create a chunk or block a worker waiting for the server.
    protected static BlockState read(BlockGetter view, BlockPos pos) {
        if (view instanceof ServerLevel server && server.getServer() != null) {
            if (!server.getServer().isSameThread()) return Blocks.AIR.defaultBlockState();
            var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
        }
        return view.getBlockState(pos);
    }

    private static boolean matches(BlockState other, Block block, Direction face) {
        return other.is(block) && occupies(other, face);
    }

    /** A detached editor or inventory model is an isolated one-block head. */
    public static Layout layout(BlockState state, BlockGetter world, BlockPos pos) {
        if (world == null || pos == null) return LAYOUTS[7 * 3];
        Block block = state.getBlock();
        Direction face = state.getValue(FACING);
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        BlockPos.MutableBlockPos p = PROBE.get();
        boolean top = !matches(read(world, p.set(x, y + 1, z)), block, face);
        BlockState below = read(world, p.set(x, y - 1, z));
        boolean bottom = !matches(below, block, face);
        int mask = (top ? 1 : 0) | (bottom ? 2 : 0);
        if (top && bottom) return LAYOUTS[7 * 3];
        if (!state.getValue(OPEN) || secondaryFacing(state) != null) return LAYOUTS[mask * 3];

        // A stepped head takes its rail from the actual moving panel below.
        // Counting neighbours at the head instead can leave a floating rail.
        BlockState panel = top ? below : state;
        int row = top ? y - 1 : y;
        Direction right = face.getClockWise();
        int dx = right.getStepX(), dz = right.getStepZ();
        boolean l = matches(read(world, p.set(x - dx, row, z - dz)), block, face);
        boolean r = matches(read(world, p.set(x + dx, row, z + dz)), block, face);
        if (!l && !r) mask |= 4;
        Wing wing = Wing.NONE;
        if (panel.getValue(OPEN) && secondaryFacing(panel) == null && !(l && r)) {
            wing = l ? Wing.LH : r ? Wing.RH : panel.getValue(JOIN) == Join.HINGE_LEFT ? Wing.LH : Wing.RH;
        }
        return LAYOUTS[mask * 3 + wing.ordinal()];
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return rotate(state, mirror.getRotation(state.getValue(FACING))).setValue(JOIN, state.getValue(JOIN).mirrored());
    }

    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        return ctx.getItemInHand().is(asItem()) && corner(state, ctx) != null;
    }

    private static Join corner(BlockState state, BlockPlaceContext ctx) {
        if (secondaryFacing(state) != null) return null;
        Direction side = ctx.getClickedFace();
        boolean direct = ctx.replacingClickedOnBlock();
        if (direct && (side.getAxis().isVertical() || ctx.isSecondaryUseActive())) return null;
        Direction requested = !direct && side.getAxis().isHorizontal()
                ? side : ctx.getHorizontalDirection().getOpposite();
        Direction face = state.getValue(FACING);
        if (requested.getAxis() == face.getAxis()
                || matches(read(ctx.getLevel(), ctx.getClickedPos().relative(requested)), state.getBlock(), face)) return null;
        return requested == face.getClockWise() ? Join.CORNER_RIGHT : Join.CORNER_LEFT;
    }

    private static Direction connectedFace(BlockState other, Direction side, Direction preferred) {
        Direction first = other.getValue(FACING), second = secondaryFacing(other);
        if (side.getAxis().isVertical()) {
            return second != null && second.getAxis() == preferred.getAxis() ? second : first;
        }
        return side.getAxis() != first.getAxis() ? first : second;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState existing = world.getBlockState(pos);
        if (existing.is(this)) {
            Join turn = corner(existing, ctx);
            return turn == null ? null : existing.setValue(JOIN, turn);
        }
        Direction side = ctx.getClickedFace();
        Direction face = side.getAxis().isHorizontal() ? side : ctx.getHorizontalDirection().getOpposite();
        BlockState clicked = read(world, pos.relative(side.getOpposite()));
        Direction layer = StackableLayer.singleVerticalFace(clicked);
        if (layer != null && side.getAxis() != layer.getAxis() && clicked.getValue(LayerVerticalBlock.LAYERS) == 2) {
            face = layer;
        }

        BlockState source = clicked;
        Direction plane = clicked.is(this) ? connectedFace(clicked, side, face) : null;
        if (plane == null) {
            for (Direction d : SIDES) {
                BlockState other = read(world, pos.relative(d));
                if (!other.is(this)) continue;
                Direction candidate = connectedFace(other, d, face);
                if (candidate != null && candidate.getAxis() == face.getAxis()) {
                    source = other;
                    plane = candidate;
                    break;
                }
            }
        }
        if (plane != null) {
            Join hinge = secondaryFacing(source) == null ? source.getValue(JOIN) : hinge(ctx, plane);
            return source.setValue(FACING, plane).setValue(JOIN, hinge);
        }
        return defaultBlockState().setValue(FACING, face).setValue(JOIN, hinge(ctx, face))
                .setValue(OPEN, world.hasNeighborSignal(pos));
    }

    private static Join hinge(BlockPlaceContext ctx, Direction facing) {
        BlockPos pos = ctx.getClickedPos();
        Direction right = facing.getClockWise();
        int score = 0;
        for (int i = 0; i < 2; i++) {
            BlockPos a = pos.above(i).relative(right), b = pos.above(i).relative(right.getOpposite());
            if (read(ctx.getLevel(), a).isSolidRender(ctx.getLevel(), a)) score++;
            if (read(ctx.getLevel(), b).isSolidRender(ctx.getLevel(), b)) score--;
        }
        if (score != 0) return score > 0 ? Join.HINGE_LEFT : Join.HINGE_RIGHT;
        double x = ctx.getClickLocation().x - pos.getX() - .5, z = ctx.getClickLocation().z - pos.getZ() - .5;
        return x * right.getStepX() + z * right.getStepZ() < 0 ? Join.HINGE_LEFT : Join.HINGE_RIGHT;
    }

    @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (world.isClientSide()) return;
        // Extension normally inherits the only neighbour's settings. Walk the
        // component only when joining runs that actually disagree.
        for (Direction d : SIDES) {
            BlockState neighbour = read(world, pos.relative(d));
            if (joined(state, d, neighbour) && !sameSettings(state, neighbour)) {
                sync(world, pos, state);
                break;
            }
        }
    }

    @Override public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (!world.isClientSide() && oldState.is(this) && !SYNCING.get() && !sameSettings(state, oldState)) {
            sync(world, pos, state);
        }
    }

    @Override public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                                         Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis().isVertical()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide()) return ItemInteractionResult.SUCCESS;
        boolean open = !state.getValue(OPEN);
        if (!(player instanceof ServerPlayer server)
                || !OptionPolicy.apply(server, pos, state, state.setValue(OPEN, open))) return ItemInteractionResult.FAIL;
        world.playSound(null, pos, open ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE,
                SoundSource.BLOCKS, 1, 1);
        world.gameEvent(player, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        return ItemInteractionResult.CONSUME;
    }

    @Override public void neighborChanged(BlockState state, Level world, BlockPos pos,
                                          Block block, BlockPos from, boolean notify) {
        if (!world.isClientSide() && !state.getValue(OPEN) && !SYNCING.get() && world.hasNeighborSignal(pos)) {
            sync(world, pos, state.setValue(OPEN, true));
        }
    }

    @Override public void playerDestroy(Level world, Player player, BlockPos pos, BlockState state,
                                      BlockEntity entity, ItemStack tool) {
        super.playerDestroy(world, player, pos, state, entity, tool);
        if (!world.isClientSide() && !player.getAbilities().instabuild && secondaryFacing(state) != null) {
            popResource(world, pos, new ItemStack(this));
        }
    }

    private static boolean sameSettings(BlockState a, BlockState b) {
        return a.getValue(OPEN) == b.getValue(OPEN) && a.getValue(GLASS) == b.getValue(GLASS) && a.getValue(SILL_SIDE) == b.getValue(SILL_SIDE);
    }

    private static boolean sharesPlane(Direction plane, Direction offset, BlockState neighbour) {
        return plane != null && plane.getAxis() != offset.getAxis() && occupies(neighbour, plane);
    }

    private boolean joined(BlockState state, Direction offset, BlockState neighbour) {
        return neighbour.is(this) && (sharesPlane(state.getValue(FACING), offset, neighbour)
                || sharesPlane(secondaryFacing(state), offset, neighbour));
    }

    @Override public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState state = ClusterRecalcSafety.getBlockState(world, seed);
        return state.is(this) ? sync(world, seed, state) : ClusterRecalcResult.none();
    }

    public boolean applyOptions(ServerPlayer player, BlockPos pos, BlockState desired) {
        return sync(player.serverLevel(), pos, desired, player).recalculated();
    }

    private ClusterRecalcResult sync(Level world, BlockPos seed, BlockState settings) {
        return sync(world, seed, settings, null);
    }

    private ClusterRecalcResult sync(Level world, BlockPos seed, BlockState settings, ServerPlayer player) {
        Set<BlockPos> component = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        BlockPos anchor = seed.immutable();
        component.add(anchor);
        todo.add(anchor);
        ClusterRecalcSafety.claim(anchor);
        while (!todo.isEmpty()) {
            BlockPos pos = todo.remove();
            BlockState state = world.getBlockState(pos);
            for (Direction d : SIDES) {
                if (d.getAxis() == state.getValue(FACING).getAxis() && secondaryFacing(state) == null) continue;
                BlockPos next = pos.relative(d);
                if (component.contains(next)) continue;
                BlockState neighbour = ClusterRecalcSafety.isActive()
                        ? ClusterRecalcSafety.getBlockState(world, next) : read(world, next);
                if (!joined(state, d, neighbour)) continue;
                if (!ClusterRecalcSafety.claim(next)) return ClusterRecalcSafety.unsafeResult(component);
                component.add(next);
                todo.add(next);
            }
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) return unsafe;
        if (player != null && !OptionPolicy.editable(player, component)) return ClusterRecalcResult.none();
        SYNCING.set(true);
        try {
            for (BlockPos pos : component) {
                BlockState before = world.getBlockState(pos);
                if (!before.is(this) || sameSettings(before, settings)) continue;
                BlockState after = before.setValue(OPEN, settings.getValue(OPEN)).setValue(GLASS, settings.getValue(GLASS))
                        .setValue(SILL_SIDE, settings.getValue(SILL_SIDE));
                world.setBlock(pos, after, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
        } finally {
            SYNCING.remove();
        }
        return new ClusterRecalcResult(component, true);
    }

    // North-authored silhouettes. All shapes and rotations are shared by every
    // material, with no shape unions or allocation in movement or raycasts.
    private enum Shape {
        FRAME(box(0, 0, 0, 16, 16, 4)),
        TURN_LEFT(Shapes.or(FRAME.north(), box(0, 0, 0, 4, 16, 16))),
        TURN_RIGHT(Shapes.or(FRAME.north(), box(12, 0, 0, 16, 16, 16))),
        HEAD_LH(Shapes.or(FRAME.north(), box(13, 0, 4, 16, 1.52, 16))),
        HEAD_RH(Shapes.or(FRAME.north(), box(0, 0, 4, 3, 1.52, 16))),
        LEAF_LH(box(13, 0, 0, 16, 16, 16)),
        LEAF_RH(box(0, 0, 0, 3, 16, 16)),
        SINGLE_LH(Shapes.or(LEAF_LH.north(), box(0, 0, 0, 1.5, 16, 4))),
        SINGLE_RH(Shapes.or(LEAF_RH.north(), box(14.5, 0, 0, 16, 16, 4))),
        POST_LEFT(box(0, 0, 0, 4, 16, 4)),
        POST_RIGHT(box(12, 0, 0, 16, 16, 4)),
        CASEMENT_HEAD_LH(wing(0, 3, true, true)),
        CASEMENT_HEAD_RH(wing(0, 3, false, true)),
        ROMAN_HEAD_LH(wing(0, 3.75, true, true)),
        ROMAN_HEAD_RH(wing(0, 3.75, false, true)),
        ROMAN_LH(wing(0, 3.75, true, false)),
        ROMAN_RH(wing(0, 3.75, false, false)),
        FAN_HEAD_LH(wing(1.65, 2.75, true, true)),
        FAN_HEAD_RH(wing(1.65, 2.75, false, true)),
        FAN_LH(wing(1.65, 2.75, true, false)),
        FAN_RH(wing(1.65, 2.75, false, false)),
        EMPTY(Shapes.empty());

        private final VoxelShape[] rotations = new VoxelShape[4];
        private final VoxelShape[] withSill = new VoxelShape[4];
        private final VoxelShape[] outward = new VoxelShape[4];
        private final VoxelShape[] inward = new VoxelShape[4];
        private final VoxelShape[][] casementSills = new VoxelShape[Style.values().length][];

        Shape(VoxelShape north) {
            rotations[0] = north;
            for (int i = 1; i < 4; i++) rotations[i] = turn(rotations[i - 1]);
        }

        static {
            for (Shape shape : values()) {
                int corner = shape.corner();
                shape.withSill[0] = Shapes.or(shape.north(), sill(corner, 0, 4, 0, 1.5));
                shape.outward[0] = Shapes.or(shape.withSill[0], sill(corner, -2.25, 0, -.875, .75));
                shape.inward[0] = Shapes.or(shape.withSill[0], sill(corner, 4, 6.25, -.875, .75));
                for (int i = 1; i < 4; i++) {
                    shape.withSill[i] = turn(shape.withSill[i - 1]);
                    shape.outward[i] = turn(shape.outward[i - 1]);
                    shape.inward[i] = turn(shape.inward[i - 1]);
                }
            }
            cacheCasementSills(Style.MODERN, 2.27, LEAF_LH, LEAF_RH);
            cacheCasementSills(Style.ROMANESQUE, 2.40, ROMAN_LH, ROMAN_RH);
            cacheCasementSills(Style.BYZANTINE, 2.29, FAN_LH, FAN_RH);
        }

        private int corner() {
            return this == TURN_LEFT || this == POST_LEFT ? 3 : this == TURN_RIGHT || this == POST_RIGHT ? 1 : 0;
        }

        // Only these eight silhouettes can reach a casement's bottom row.
        // The projecting nose is selectable, while collision retains just the threshold.
        private static void cacheCasementSills(Style style, double reach, Shape left, Shape right) {
            for (Shape shape : new Shape[]{FRAME, TURN_LEFT, TURN_RIGHT, POST_LEFT, POST_RIGHT, EMPTY, left, right}) {
                VoxelShape[] picks = new VoxelShape[8];
                picks[0] = Shapes.or(shape.withSill[0], sill(shape.corner(), -reach, 0, 0, 1.5));
                picks[4] = Shapes.or(shape.withSill[0], sill(shape.corner(), 4, 4 + reach, 0, 1.5));
                for (int i = 1; i < 4; i++) {
                    picks[i] = turn(picks[i - 1]);
                    picks[4 + i] = turn(picks[3 + i]);
                }
                shape.casementSills[style.ordinal()] = picks;
            }
        }

        VoxelShape north() { return rotations[0]; }

        private static VoxelShape wing(double jamb, double depth, boolean left, boolean head) {
            double x = left ? 16 - jamb - depth : jamb;
            VoxelShape leaf = box(x, 0, 0, x + depth, head ? .85 : 16, 16 - jamb);
            if (head) return Shapes.or(FRAME.north(), leaf);
            if (jamb == 0) return leaf;
            double base = left ? 16 - jamb : 0;
            return Shapes.or(leaf, box(base, 0, 0, base + jamb, 16, 4));
        }

        private static VoxelShape sill(int corner, double z0, double z1, double y0, double y1) {
            VoxelShape primary = box(0, y0, z0, 16, y1, z1);
            if (corner == 0) return primary;
            VoxelShape secondary = primary;
            for (int i = 0; i < corner; i++) secondary = turn(secondary);
            return Shapes.or(primary, secondary);
        }

        private static VoxelShape box(double x0, double y0, double z0, double x1, double y1, double z1) {
            return Block.box(x0, y0, z0, x1, y1, z1);
        }

        private static VoxelShape turn(VoxelShape shape) {
            VoxelShape[] result = {Shapes.empty()};
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> result[0] = Shapes.or(result[0],
                    Shapes.box(1 - z1, y0, x0, 1 - z0, y1, x1)));
            return result[0];
        }

        static Shape frame(BlockState state) {
            return switch (state.getValue(JOIN)) {
                case CORNER_LEFT -> TURN_LEFT;
                case CORNER_RIGHT -> TURN_RIGHT;
                default -> FRAME;
            };
        }

        static Shape select(BlockState state, Layout row) {
            if (!state.getValue(OPEN)) return frame(state);
            if (state.getBlock() instanceof CasementWindowBlock window) {
                Wing wing = row.top() ? row.topRail() : row.wing();
                if (wing != Wing.NONE) {
                    boolean left = wing == Wing.LH;
                    return switch (window.style()) {
                        case MODERN -> row.top() ? left ? CASEMENT_HEAD_LH : CASEMENT_HEAD_RH
                                : left ? LEAF_LH : LEAF_RH;
                        case ROMANESQUE -> row.top() ? left ? ROMAN_HEAD_LH : ROMAN_HEAD_RH
                                : left ? ROMAN_LH : ROMAN_RH;
                        case BYZANTINE -> row.top() ? left ? FAN_HEAD_LH : FAN_HEAD_RH
                                : left ? FAN_LH : FAN_RH;
                    };
                }
            }
            if (row.top()) return switch (row.topRail()) {
                case LH -> HEAD_LH;
                case RH -> HEAD_RH;
                case NONE -> frame(state);
            };
            return switch (state.getValue(JOIN)) {
                case CORNER_LEFT -> POST_LEFT;
                case CORNER_RIGHT -> POST_RIGHT;
                default -> switch (row.wing()) {
                    case LH -> row.single() ? SINGLE_LH : LEAF_LH;
                    case RH -> row.single() ? SINGLE_RH : LEAF_RH;
                    case NONE -> EMPTY;
                };
            };
        }
    }

    private static int rotation(BlockState state) {
        return (state.getValue(FACING).get2DDataValue() + 2) & 3;
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (!state.getValue(OPEN)) return Shape.frame(state).rotations[rotation(state)];
        Layout row = layout(state, world, pos);
        Shape shape = Shape.select(state, row);
        return (row.bottom() && state.getValue(SILL_SIDE) != SillSide.NONE ? shape.withSill : shape.rotations)[rotation(state)];
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Layout row = layout(state, world, pos);
        Shape shape = Shape.select(state, row);
        int index = rotation(state);
        if (row.bottom() && state.getValue(SILL_SIDE) != SillSide.NONE) {
            boolean inward = state.getValue(SILL_SIDE) == SillSide.INWARD;
            if (state.getBlock() instanceof CasementWindowBlock window)
                return shape.casementSills[window.style().ordinal()][index + (inward ? 4 : 0)];
            return (inward ? shape.inward : shape.outward)[index];
        }
        // Even with no glass or collision, the run can still be closed from its centre.
        return (shape == Shape.EMPTY ? Shape.FRAME : shape).rotations[index];
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        // Vanilla may cache culling by state alone. An open centre can be empty.
        return state.getValue(OPEN) ? Shapes.empty() : Shape.frame(state).rotations[rotation(state)];
    }
}
