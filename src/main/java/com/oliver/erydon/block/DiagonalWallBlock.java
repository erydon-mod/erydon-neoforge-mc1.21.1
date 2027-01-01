package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.state.ClusterManualLockState;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceArray;

public class DiagonalWallBlock extends WallBlock implements ClusterRebuildableBlock {
    public static final BooleanProperty NORTH_EAST = BooleanProperty.create("north_east");
    public static final BooleanProperty SOUTH_EAST = BooleanProperty.create("south_east");
    public static final BooleanProperty SOUTH_WEST = BooleanProperty.create("south_west");
    public static final BooleanProperty NORTH_WEST = BooleanProperty.create("north_west");

    // Keep the original persisted key so existing test worlds retain their selected spacing.
    private static final String PIER_SPACING_SCOPE =
            ClusterManualLockState.GEORGIAN_WALL_SCOPE + "_corner_spacing";
    private static final VoxelShape PIER_SHAPE =
            Block.box(2.13133D, 0.0D, 2.13133D, 13.86867D, 16.0D, 13.86867D);
    private static final VoxelShape NORTH_PIER_STUB_SHAPE =
            Block.box(4.75D, 0.0D, 0.0D, 11.25D, 16.0D, 4.2D);
    private static final VoxelShape EAST_PIER_STUB_SHAPE =
            Block.box(11.8D, 0.0D, 4.75D, 16.0D, 16.0D, 11.25D);
    private static final VoxelShape SOUTH_PIER_STUB_SHAPE =
            Block.box(4.75D, 0.0D, 11.8D, 11.25D, 16.0D, 16.0D);
    private static final VoxelShape WEST_PIER_STUB_SHAPE =
            Block.box(0.0D, 0.0D, 4.75D, 4.2D, 16.0D, 11.25D);
    private static final VoxelShape POST_SHAPE = Block.box(4.0D, 0.0D, 4.0D, 12.0D, 16.0D, 12.0D);
    private static final VoxelShape NORTH_LOW_SHAPE = Block.box(5.0D, 0.0D, 0.0D, 11.0D, 14.0D, 8.0D);
    private static final VoxelShape EAST_LOW_SHAPE = Block.box(8.0D, 0.0D, 5.0D, 16.0D, 14.0D, 11.0D);
    private static final VoxelShape SOUTH_LOW_SHAPE = Block.box(5.0D, 0.0D, 8.0D, 11.0D, 14.0D, 16.0D);
    private static final VoxelShape WEST_LOW_SHAPE = Block.box(0.0D, 0.0D, 5.0D, 8.0D, 14.0D, 11.0D);
    private static final VoxelShape NORTH_EAST_SHAPE = createNorthEastShape(14.0D);
    private static final VoxelShape SOUTH_EAST_SHAPE = createSouthEastShape(14.0D);
    private static final VoxelShape SOUTH_WEST_SHAPE = createSouthWestShape(14.0D);
    private static final VoxelShape NORTH_WEST_SHAPE = createNorthWestShape(14.0D);
    // Clockwise from north, in the same order as cardinalMask and diagonalMask.
    private static final VoxelShape[] PIER_STUBS = {
            NORTH_PIER_STUB_SHAPE, EAST_PIER_STUB_SHAPE, SOUTH_PIER_STUB_SHAPE, WEST_PIER_STUB_SHAPE};
    private static final VoxelShape[] SIDES = {NORTH_LOW_SHAPE, EAST_LOW_SHAPE, SOUTH_LOW_SHAPE, WEST_LOW_SHAPE};
    private static final VoxelShape[] DIAGONALS = {
            NORTH_EAST_SHAPE, SOUTH_EAST_SHAPE, SOUTH_WEST_SHAPE, NORTH_WEST_SHAPE};
    private static final AtomicReferenceArray<VoxelShape> CULLING_SHAPES = new AtomicReferenceArray<>(GeorgianWallConnectionPolicy.FLAT_SHAPE_COUNT);

    // A placement queues ticks at several positions on the same run. Remember
    // only the last successful component on this server thread (at most 512
    // positions) and discard it on any intervening block edit.
    private record ScheduledRun(WeakReference<ServerLevel> world, int tick,
                                GeorgianWallPierSpacing spacing, Set<BlockPos> positions) {}
    private static final ThreadLocal<ScheduledRun> LAST_RUN = new ThreadLocal<>();

    private final boolean tracery;

    public DiagonalWallBlock(Properties settings) {
        this(settings, false);
    }

    public DiagonalWallBlock(Properties settings, boolean tracery) {
        // Incline geometry is derived from the live stair/slab support, so the
        // vanilla per-state shape cache must not replace it with a flat shape.
        super(settings.dynamicShape());
        this.tracery = tracery;
        registerDefaultState(defaultBlockState()
                .setValue(NORTH_EAST, false)
                .setValue(SOUTH_EAST, false)
                .setValue(SOUTH_WEST, false)
                .setValue(NORTH_WEST, false));
    }

    // Editor transforms are state-only: never resolve neighbours or rebuild shapes here.
    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState rotated = super.rotate(state, rotation);
        return switch (rotation) {
            case NONE -> rotated;
            case CLOCKWISE_90 -> rotated
                    .setValue(NORTH_EAST, state.getValue(NORTH_WEST))
                    .setValue(SOUTH_EAST, state.getValue(NORTH_EAST))
                    .setValue(SOUTH_WEST, state.getValue(SOUTH_EAST))
                    .setValue(NORTH_WEST, state.getValue(SOUTH_WEST));
            case CLOCKWISE_180 -> rotated
                    .setValue(NORTH_EAST, state.getValue(SOUTH_WEST))
                    .setValue(SOUTH_EAST, state.getValue(NORTH_WEST))
                    .setValue(SOUTH_WEST, state.getValue(NORTH_EAST))
                    .setValue(NORTH_WEST, state.getValue(SOUTH_EAST));
            case COUNTERCLOCKWISE_90 -> rotated
                    .setValue(NORTH_EAST, state.getValue(SOUTH_EAST))
                    .setValue(SOUTH_EAST, state.getValue(SOUTH_WEST))
                    .setValue(SOUTH_WEST, state.getValue(NORTH_WEST))
                    .setValue(NORTH_WEST, state.getValue(NORTH_EAST));
        };
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState mirrored = super.mirror(state, mirror);
        return switch (mirror) {
            case NONE -> mirrored;
            case LEFT_RIGHT -> mirrored
                    .setValue(NORTH_EAST, state.getValue(SOUTH_EAST))
                    .setValue(SOUTH_EAST, state.getValue(NORTH_EAST))
                    .setValue(SOUTH_WEST, state.getValue(NORTH_WEST))
                    .setValue(NORTH_WEST, state.getValue(SOUTH_WEST));
            case FRONT_BACK -> mirrored
                    .setValue(NORTH_EAST, state.getValue(NORTH_WEST))
                    .setValue(SOUTH_EAST, state.getValue(SOUTH_WEST))
                    .setValue(SOUTH_WEST, state.getValue(SOUTH_EAST))
                    .setValue(NORTH_WEST, state.getValue(NORTH_EAST));
        };
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) {
            return null;
        }
        GeorgianWallPierSpacing spacing = inheritedPierSpacing(context.getLevel(), context.getClickedPos(), state);
        return withDiagonalProperties(state, context.getLevel(), context.getClickedPos(), spacing);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        boolean preserveStartingPier = (isStartingPierMarker(state) || isIsolatedPierSection(state))
                && !isSlopeRunSection(world, pos, state);
        BlockState updated = super.updateShape(state, direction, neighborState, world, pos, neighborPos);
        if (world instanceof ServerLevel serverWorld && !ClusterRecalcSafety.isActive()) {
            serverWorld.scheduleTick(pos, this, 1);
        }
        return withDiagonalProperties(updated, world, pos, pierSpacing(world, pos), preserveStartingPier);
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (!oldState.is(this)) {
            refreshSlopeNeighbours(world, pos);
        }
        if (world.isClientSide || oldState.is(this)) {
            return;
        }
        setPierSpacing(world, pos, inheritedPierSpacing(world, pos, state));
        updateDiagonalNeighbors(world, pos);
        scheduleWallRebuild(world, pos);
        scheduleNearbyWallRebuilds(world, pos, state, false);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, world, pos, newState, moved);
        if (!state.is(newState.getBlock())) {
            refreshSlopeNeighbours(world, pos);
        }
        if (!world.isClientSide && !state.is(newState.getBlock())) {
            if (!sameStyle(state, newState)) {
                LAST_RUN.remove();
                clearPierSpacing(world, pos);
            }
            updateDiagonalNeighbors(world, pos);
            scheduleNearbyWallRebuilds(world, pos, state, true);
        }
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis().isVertical()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && changeSpacing(server, pos, true, false)
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }

    public boolean changeSpacing(ServerPlayer player, BlockPos pos, boolean update, boolean reverse) {
        var world = player.serverLevel();
        var current = pierSpacing(world, pos);
        if (!update) {
            player.displayClientMessage(Component.translatable("message.erydon.georgian_wall.pier_spacing",
                    Component.translatable(current.translationKey())), true);
            return true;
        }
        var values = GeorgianWallPierSpacing.values();
        var next = reverse ? values[Math.floorMod(current.ordinal() - 1, values.length)] : current.next();
        LAST_RUN.remove();
        var result = ClusterRecalcSafety.run(world, () -> rebuildComponent(world, pos, next, false, player));
        if (result.recalculated()) {
            player.displayClientMessage(Component.translatable(
                    "message.erydon.georgian_wall.pier_spacing",
                    Component.translatable(next.translationKey())), true);
        } else {
            player.displayClientMessage(Component.translatable(
                    "message.erydon.georgian_wall.pier_spacing.failed"), true);
        }
        return result.recalculated();
    }

    @Override
    public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        rebuildScheduledRun(world, pos);
    }

    static boolean rebuildScheduledRun(ServerLevel world, BlockPos pos) {
        int tick = world.getServer().getTickCount();
        GeorgianWallPierSpacing spacing = pierSpacing(world, pos);
        ScheduledRun previous = LAST_RUN.get();
        if (previous != null && previous.tick == tick && previous.world.get() == world
                && previous.spacing == spacing && previous.positions.contains(pos)) return false;
        LAST_RUN.remove();
        var result = ClusterRecalcSafety.run(world, () -> rebuildComponent(world, pos.immutable(), spacing, false));
        if (result.recalculated()) {
            LAST_RUN.set(new ScheduledRun(new WeakReference<>(world), tick, spacing, result.positions()));
        }
        return result.recalculated();
    }

    /** Preserve the previous occlusion used by face culling and lighting. */
    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return interactionShape(state, world, pos, true);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return interactionShape(state, world, pos, false);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return interactionShape(state, world, pos, false);
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return interactionShape(state, world, pos, false);
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        LAST_RUN.remove();
        return rebuildComponent(world, seed, pierSpacing(world, seed), true);
    }

    private static ClusterRecalcResult rebuildComponent(Level world, BlockPos seed,
                                                        GeorgianWallPierSpacing spacing, boolean repairCardinals) {
        return rebuildComponent(world, seed, spacing, repairCardinals, null);
    }

    private static ClusterRecalcResult rebuildComponent(Level world, BlockPos seed,
            GeorgianWallPierSpacing spacing, boolean repairCardinals, ServerPlayer player) {
        if (!(world.getBlockState(seed).getBlock() instanceof DiagonalWallBlock)) {
            return ClusterRecalcResult.none();
        }

        Set<BlockPos> component = collectConnectedComponent(world, seed);
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        if (player != null && !OptionPolicy.editable(player, component)) return ClusterRecalcResult.none();
        setPierSpacing(world, component, spacing);
        // Connectivity depends on the walls and supports present, not on
        // temporary pier markers. Plan all the markers before notifying the
        // world so a settled pier isn't removed and put back on every edit.
        Map<BlockPos, BlockState> planned = new HashMap<>();
        for (BlockPos pos : component) {
            BlockState state = world.getBlockState(pos);
            if (state.getBlock() instanceof DiagonalWallBlock block) {
                BlockState sides = repairCardinals ? block.rebuildCardinalSides(state, world, pos) : state;
                planned.put(pos, block.withDiagonalProperties(sides, world, pos, spacing, isStartingPierMarker(state)));
            }
        }

        Set<BlockPos> selected = planPeriodicPiers(world, planned, spacing);
        // Even listener-only writes run vanilla neighbour shape updates.
        // Remove old markers first or they can clear an adjacent new pier.
        for (BlockPos pos : component) {
            if (!selected.contains(pos)) applyWallState(world, pos, planned.get(pos));
        }
        for (BlockPos pos : selected) applyWallState(world, pos, planned.get(pos));
        return new ClusterRecalcResult(component, true);
    }

    private static void applyWallState(Level world, BlockPos pos, BlockState updated) {
        BlockState state = world.getBlockState(pos);
        if (updated != null && state.is(updated.getBlock()) && updated != state) {
            world.setBlock(pos, updated, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NORTH_EAST, SOUTH_EAST, SOUTH_WEST, NORTH_WEST);
    }

    private BlockState withDiagonalProperties(BlockState state, LevelAccessor world, BlockPos pos,
                                              GeorgianWallPierSpacing spacing) {
        return withDiagonalProperties(state, world, pos, spacing, false);
    }

    private BlockState withDiagonalProperties(BlockState state, LevelAccessor world, BlockPos pos,
                                              GeorgianWallPierSpacing spacing,
                                              boolean preserveStartingPier) {
        int rails = GeorgianWallJunction.railConnections(world, pos, state);
        var mode = GeorgianWallSlopeResolver.resolve(world, state, pos, rails);
        boolean slope = mode.isSlope();
        int oblique = slope ? 0 : GeorgianWallOblique.placementMask(world, pos, rails, state);
        boolean isolated = !slope && rails == 0 && oblique == 0;
        boolean terminal = !slope && Integer.bitCount(rails) == 1 && oblique == 0;
        BlockState connected = state;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var side = cardinalProperty(direction);
            if ((rails & GeorgianWallJunction.bit(direction)) != 0) {
                if (connected.getValue(side) == WallSide.NONE) connected = connected.setValue(side, WallSide.LOW);
            } else if (!isolated && !(terminal && (rails & GeorgianWallJunction.bit(direction.getOpposite())) != 0)) {
                connected = connected.setValue(side, WallSide.NONE);
            } else {
                BlockPos neighbour = pos.relative(direction);
                BlockState target = world.getBlockState(neighbour);
                // Vanilla may already have set this side via the walls tag. Clear
                // it even on an isolated wall or the end of a straight run.
                if (target.getBlock() instanceof DiagonalWallBlock && !sameStyle(state, target)) {
                    connected = connected.setValue(side, WallSide.NONE);
                } else if (connected.getValue(side) == WallSide.NONE && !target.isAir()) {
                    // Removing a rail can expose a previously hidden masonry end.
                    BlockState vanilla = super.updateShape(state, direction, target, world, pos, neighbour);
                    connected = connected.setValue(side, normalizedShape(vanilla.getValue(side)));
                }
            }
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            boolean realRail = (rails & GeorgianWallJunction.diagonalBit(direction)) != 0;
            boolean acceptsMasonry = isolated
                    || terminal && (rails & GeorgianWallJunction.diagonalBit(direction.getOpposite())) != 0;
            boolean connects = realRail || acceptsMasonry
                    && connectsDiagonal(connected, world, pos, direction, direction.getClockWise());
            connected = connected.setValue(diagonalProperty(direction), connects);
        }
        if (oblique != 0) {
            // A pair of oblique arms shares a single post. A bend can use the
            // existing isolated-pier or tall-cardinal marker, with no new states.
            BlockState flat = normalizeCardinalShapes(connected);
            if (spacing.piersEnabled() && (rails != 0 || GeorgianWallOblique.turns(oblique))) {
                if (cardinalMask(flat) != 0) return markFirstCardinalTall(flat.setValue(UP, false));
                if (!hasAnyDiagonal(flat)) return flat.setValue(UP, false);
            }
            return flat.setValue(UP, true);
        }
        return withPierState(connected, world, pos, spacing, preserveStartingPier, mode, rails);
    }

    private static BooleanProperty diagonalProperty(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH_EAST;
            case EAST -> SOUTH_EAST;
            case SOUTH -> SOUTH_WEST;
            case WEST -> NORTH_WEST;
            default -> throw new IllegalArgumentException("Expected a horizontal wall side");
        };
    }

    private boolean connectsDiagonal(BlockState state, BlockGetter world, BlockPos pos, Direction first, Direction second) {
        if (!cardinalPriorityAllowsDiagonal(cardinalShape(state, first), cardinalShape(state, second))) {
            return false;
        }
        BlockPos diagonalPos = pos.relative(first).relative(second);
        BlockState diagonalState = world.getBlockState(diagonalPos);
        // Georgian neighbours were routed separately, including turns through
        // a landing on the level above or below.
        return !(diagonalState.getBlock() instanceof DiagonalWallBlock)
                && isFullDiagonalCorner(diagonalState, world, diagonalPos, first, second);
    }

    static boolean cardinalPriorityAllowsDiagonal(WallSide first, WallSide second) {
        return GeorgianWallConnectionPolicy.allowsDiagonal(
                first != WallSide.NONE,
                second != WallSide.NONE);
    }

    private static boolean isFullDiagonalCorner(BlockState state, BlockGetter world, BlockPos pos,
                                                Direction first, Direction second) {
        return state.isFaceSturdy(world, pos, first.getOpposite())
                && state.isFaceSturdy(world, pos, second.getOpposite());
    }

    private static WallSide cardinalShape(BlockState state, Direction direction) {
        return state.getValue(cardinalProperty(direction));
    }

    private static EnumProperty<WallSide> cardinalProperty(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH_WALL;
            case EAST -> EAST_WALL;
            case SOUTH -> SOUTH_WALL;
            case WEST -> WEST_WALL;
            default -> throw new IllegalArgumentException("Expected a horizontal wall side");
        };
    }

    private static void updateDiagonalNeighbors(Level world, BlockPos pos) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();

        neighborPos.set(x + 1, y, z - 1);
        updateDiagonalNeighbor(world, neighborPos);
        neighborPos.set(x + 1, y, z + 1);
        updateDiagonalNeighbor(world, neighborPos);
        neighborPos.set(x - 1, y, z + 1);
        updateDiagonalNeighbor(world, neighborPos);
        neighborPos.set(x - 1, y, z - 1);
        updateDiagonalNeighbor(world, neighborPos);
    }

    public static void refreshAroundChangedBlock(Level world, BlockPos pos) {
        if (world.isClientSide) return;
        LAST_RUN.remove();
        if (!ClusterRecalcSafety.isActive()) updateDiagonalNeighbors(world, pos);
    }

    private static void updateDiagonalNeighbor(Level world, BlockPos pos) {
        // This hook runs four times for every block edit, including worlds
        // without Georgian walls. Avoid even opening the spacing data there.
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof DiagonalWallBlock block) {
            block.refreshWallAt(world, pos, state);
            scheduleWallRebuild(world, pos);
        }
    }

    private static boolean refreshWallAt(Level world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.getBlock() instanceof DiagonalWallBlock block && block.refreshWallAt(world, pos, state);
    }

    private boolean refreshWallAt(Level world, BlockPos pos, BlockState state) {
        BlockState updated = withDiagonalProperties(state, world, pos, pierSpacing(world, pos), isStartingPierMarker(state));
        if (updated == state) return false;
        world.setBlock(pos.immutable(), updated, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        return true;
    }

    private BlockState rebuildCardinalSides(BlockState saved, Level world, BlockPos pos) {
        // Replay vanilla's connection rules for structures and old saves whose
        // side properties missed a neighbour update. Keep our pier markers and
        // the stored water state independent of vanilla's post-height choice.
        BlockState sides = saved;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbourPos = pos.relative(direction);
            BlockState neighbour = world.getBlockState(neighbourPos);
            EnumProperty<WallSide> property = cardinalProperty(direction);
            boolean connected = neighbour.getBlock() instanceof DiagonalWallBlock
                    ? sameStyle(saved, neighbour)
                    : super.updateShape(sides, direction, neighbour, world, pos, neighbourPos)
                            .getValue(property) != WallSide.NONE;
            if (connected != (sides.getValue(property) != WallSide.NONE)) {
                sides = sides.setValue(property, connected ? WallSide.LOW : WallSide.NONE);
            }
        }
        return sides;
    }

    private static Set<BlockPos> collectConnectedComponent(BlockGetter world, BlockPos seed) {
        Set<BlockPos> component = new LinkedHashSet<>();
        BlockState owner = ClusterRecalcSafety.getBlockState(world, seed);
        if (!(owner.getBlock() instanceof DiagonalWallBlock)) {
            return component;
        }

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        if (!ClusterRecalcSafety.claim(seed)) {
            return component;
        }
        component.add(seed);
        queue.add(seed);

        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            for (BlockPos neighbor : connectedNeighbours(world, pos)) {
                if (component.contains(neighbor)
                        || !sameStyle(owner, ClusterRecalcSafety.getBlockState(world, neighbor))) {
                    continue;
                }
                if (!ClusterRecalcSafety.claim(neighbor)) {
                    return component;
                }
                component.add(neighbor);
                queue.add(neighbor);
            }
        }

        return component;
    }

    private static List<BlockPos> planarNeighbours(BlockPos pos) {
        return List.of(
                pos.north(),
                pos.east(),
                pos.south(),
                pos.west(),
                pos.north().east(),
                pos.east().south(),
                pos.south().west(),
                pos.west().north()
        );
    }

    private static Set<BlockPos> connectedNeighbours(BlockGetter world, BlockPos pos) {
        Set<BlockPos> neighbours = new LinkedHashSet<>(planarNeighbours(pos));
        GeorgianWallOblique.addNeighbours(world, pos, neighbours);
        GeorgianWallSlopeResolver.addVerticalNeighbours(world, pos, neighbours);
        return neighbours;
    }

    private static VoxelShape cachedCullingShape(boolean pier, boolean post, int cardinal, int diagonal) {
        int index = GeorgianWallConnectionPolicy.flatShapeKey(pier, post, cardinal, diagonal);
        VoxelShape shape = CULLING_SHAPES.get(index);
        if (shape != null) return shape;
        synchronized (CULLING_SHAPES) {
            shape = CULLING_SHAPES.get(index);
            if (shape == null) {
                shape = pier ? PIER_SHAPE : post ? POST_SHAPE : Shapes.empty();
                shape = addArms(shape, cardinal, pier ? PIER_STUBS : SIDES);
                shape = addArms(shape, diagonal, DIAGONALS);
                CULLING_SHAPES.set(index, shape);
            }
        }
        return shape;
    }

    private static VoxelShape addArms(VoxelShape shape, int mask, VoxelShape[] arms) {
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            shape = Shapes.or(shape, arms[Integer.numberOfTrailingZeros(bits)]);
        }
        return shape;
    }

    private static VoxelShape interactionShape(BlockState state, BlockGetter world, BlockPos pos, boolean culling) {
        if (state.getBlock() instanceof DiagonalWallBlock wall && wall.tracery) {
            // Both sides of the pierced web are visible through its openings.
            return culling ? Shapes.empty() : GothicWallLayout.resolve(world, state, pos).shape();
        }
        GeorgianWallSlopeResolver.Mode mode = GeorgianWallSlopeResolver.resolve(world, state, pos);
        boolean checkEnds = !culling && world != EmptyBlockGetter.INSTANCE
                && !(world instanceof ServerLevel server && !server.getServer().isSameThread());
        if (mode.isSlope()) {
            var joins = GeorgianWallJunction.slopeArms(world, pos, state, mode);
            int arms = joins.rails();
            boolean pier = arms != 0 && GeorgianWallJunction.hasPier(state, mode);
            int closed = checkEnds ? GeorgianWallJunction.closedFlightEnds(world, pos, mode, state) : 0;
            int oblique = culling ? 0 : GeorgianWallOblique.visibleMask(world, pos, state);
            return GeorgianWallInteractionShapes.shapeFor(mode, arms, joins.columns(), closed, oblique, pier,
                    pier ? GeorgianWallPierFooting.at(world, pos, mode) : GeorgianWallPierFooting.FLAT);
        }
        WallSide north = state.getValue(NORTH_WALL), east = state.getValue(EAST_WALL);
        WallSide south = state.getValue(SOUTH_WALL), west = state.getValue(WEST_WALL);
        int cardinal = cardinalMask(north, east, south, west), diagonal = diagonalMask(state);
        boolean up = state.getValue(UP);
        boolean pier = hasTallCardinal(north, east, south, west) || !up && cardinal == 0 && diagonalPier(diagonal);
        boolean post = up && !pier;
        if (culling) return cachedCullingShape(pier, post, cardinal, diagonal);
        int candidates = GeorgianWallOblique.candidates(cardinal, diagonal, up);
        int oblique = GeorgianWallOblique.mask(world, pos, candidates, state);
        if (!checkEnds) return GeorgianWallFlatShapes.get(pier, post, cardinal, diagonal, oblique);
        var ends = GeorgianWallJunction.flatEnds(world, pos, state);
        if (ends.foreign() != 0) {
            int foreign = GeorgianWallOblique.northFirst(ends.foreign());
            cardinal &= ~(foreign & 15);
            diagonal &= ~(foreign >>> 4);
        }
        return GeorgianWallFlatShapes.get(pier, post, cardinal, diagonal, oblique, ends.rails(), ends.columns());
    }

    private static BlockState withPierState(BlockState state,
                                            BlockGetter world,
                                            BlockPos pos,
                                            GeorgianWallPierSpacing spacing,
                                            boolean preserveStartingPier, GeorgianWallSlopeResolver.Mode mode, int rails) {
        BlockState normalized = normalizeCardinalShapes(state);
        if (mode.isSlope()) {
            boolean pier = spacing.piersEnabled() && GeorgianWallJunction.levelArms(rails, mode, true) != 0;
            return normalized.setValue(UP, !pier);
        }
        if (GeorgianWallSlopeResolver.isPierFreeShallowStairEndpoint(world, normalized, pos)) {
            return normalized.setValue(UP, true);
        }

        int cardinals = cardinalMask(normalized);
        int diagonals = diagonalMask(normalized);
        if (GeorgianWallConnectionPolicy.hasConnectionTurn(cardinals, diagonals)) {
            if (!spacing.piersEnabled()) {
                return normalized.setValue(UP, true);
            }
            return markFirstCardinalTall(normalized.setValue(UP, false));
        }
        if (spacing.piersEnabled() && cardinals != 0 && (preserveStartingPier || isStartingPierMarker(state))
                && !GeorgianWallJunction.besideSlopeJoint(world, pos, rails)) {
            return markFirstCardinalTall(normalized.setValue(UP, true));
        }

        // Turns were handled above, so two remaining arms must be opposite.
        if (diagonals != 0) return normalized.setValue(UP, Integer.bitCount(diagonals) != 2);
        if (cardinals == 0) return normalized.setValue(UP, !spacing.piersEnabled());
        return Integer.bitCount(cardinals) == 2 ? normalized.setValue(UP, false) : normalized;
    }

    private static BlockState normalizeCardinalShapes(BlockState state) {
        if (state.getValue(NORTH_WALL) == WallSide.TALL) state = state.setValue(NORTH_WALL, WallSide.LOW);
        if (state.getValue(EAST_WALL) == WallSide.TALL) state = state.setValue(EAST_WALL, WallSide.LOW);
        if (state.getValue(SOUTH_WALL) == WallSide.TALL) state = state.setValue(SOUTH_WALL, WallSide.LOW);
        if (state.getValue(WEST_WALL) == WallSide.TALL) state = state.setValue(WEST_WALL, WallSide.LOW);
        return state;
    }

    private static WallSide normalizedShape(WallSide shape) {
        return shape == WallSide.NONE ? WallSide.NONE : WallSide.LOW;
    }

    private static BlockState markFirstCardinalTall(BlockState state) {
        if (state.getValue(NORTH_WALL) != WallSide.NONE) {
            return state.setValue(NORTH_WALL, WallSide.TALL);
        }
        if (state.getValue(EAST_WALL) != WallSide.NONE) {
            return state.setValue(EAST_WALL, WallSide.TALL);
        }
        if (state.getValue(SOUTH_WALL) != WallSide.NONE) {
            return state.setValue(SOUTH_WALL, WallSide.TALL);
        }
        if (state.getValue(WEST_WALL) != WallSide.NONE) {
            return state.setValue(WEST_WALL, WallSide.TALL);
        }
        return state;
    }

    private static BlockState withPeriodicPierMarker(BlockState state, boolean selected) {
        BlockState normalized = normalizeCardinalShapes(state);
        int cardinals = cardinalMask(normalized);
        if (!GeorgianWallConnectionPolicy.isStraightRunSection(cardinals, diagonalMask(normalized))) {
            return normalized;
        }
        if (!selected) {
            return normalized.setValue(UP, Integer.bitCount(cardinals) == 1);
        }
        return markConnectedCardinalsTall(normalized.setValue(UP, false));
    }

    private static BlockState markConnectedCardinalsTall(BlockState state) {
        BlockState marked = state;
        if (marked.getValue(NORTH_WALL) != WallSide.NONE) {
            marked = marked.setValue(NORTH_WALL, WallSide.TALL);
        }
        if (marked.getValue(EAST_WALL) != WallSide.NONE) {
            marked = marked.setValue(EAST_WALL, WallSide.TALL);
        }
        if (marked.getValue(SOUTH_WALL) != WallSide.NONE) {
            marked = marked.setValue(SOUTH_WALL, WallSide.TALL);
        }
        if (marked.getValue(WEST_WALL) != WallSide.NONE) {
            marked = marked.setValue(WEST_WALL, WallSide.TALL);
        }
        return marked;
    }

    public static boolean isPierSection(BlockState state) {
        return hasTallCardinal(state) || !state.getValue(UP) && cardinalMask(state) == 0 && diagonalPier(diagonalMask(state));
    }

    // With no cardinal side or ordinary post, both an isolated wall and a turn use a pier.
    private static boolean diagonalPier(int diagonals) {
        return diagonals == 0 || GeorgianWallConnectionPolicy.hasConnectionTurn(0, diagonals);
    }

    public static List<Direction> pierStubDirections(BlockState state) {
        if (!isPierSection(state)) {
            return List.of();
        }
        List<Direction> directions = new ArrayList<>(4);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (cardinalShape(state, direction) != WallSide.NONE) {
                directions.add(direction);
            }
        }
        return List.copyOf(directions);
    }

    private static boolean isIsolatedPierSection(BlockState state) {
        return !state.getValue(UP)
                && cardinalMask(state) == 0
                && !hasAnyDiagonal(state);
    }

    private static boolean isStartingPierMarker(BlockState state) {
        return state.getValue(UP) && hasTallCardinal(state);
    }

    boolean hasTracery() { return tracery; }

    // Finishes can mix along a run. The two rail profiles cannot meet.
    static boolean sameStyle(BlockState first, BlockState second) {
        return first.getBlock() instanceof DiagonalWallBlock a
                && second.getBlock() instanceof DiagonalWallBlock b && a.tracery == b.tracery;
    }

    static boolean hasTallCardinal(BlockState state) {
        return hasTallCardinal(state.getValue(NORTH_WALL), state.getValue(EAST_WALL), state.getValue(SOUTH_WALL), state.getValue(WEST_WALL));
    }

    private static boolean hasTallCardinal(WallSide north, WallSide east, WallSide south, WallSide west) {
        return north == WallSide.TALL || east == WallSide.TALL || south == WallSide.TALL || west == WallSide.TALL;
    }

    private static Direction.Axis straightAxis(BlockState state) {
        int cardinals = cardinalMask(state);
        if (!GeorgianWallConnectionPolicy.isStraightRunSection(cardinals, diagonalMask(state))) return null;
        return (cardinals & 0b0101) != 0 ? Direction.Axis.Z : Direction.Axis.X;
    }

    private static boolean hasAnyDiagonal(BlockState state) {
        return state.getValue(NORTH_EAST)
                || state.getValue(SOUTH_EAST)
                || state.getValue(SOUTH_WEST)
                || state.getValue(NORTH_WEST);
    }

    private static Set<BlockPos> planPeriodicPiers(Level world, Map<BlockPos, BlockState> planned,
                                                   GeorgianWallPierSpacing spacing) {
        Map<BlockPos, Direction.Axis> candidates = new HashMap<>();
        Set<BlockPos> fixedPiers = new HashSet<>();
        for (var entry : planned.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();
            Direction.Axis axis = straightAxis(state);
            if (axis == null && spacing.interval() <= 0) continue;
            var mode = GeorgianWallSlopeResolver.resolve(world, state, pos);
            if (mode.isSlope()) {
                if (GeorgianWallJunction.hasPier(state, mode)) fixedPiers.add(pos);
                continue;
            }
            if (axis == null || GeorgianWallOblique.visibleMask(world, pos, state) != 0) {
                if (isPierSection(state)) fixedPiers.add(pos);
            } else if (!GeorgianWallSlopeResolver.isPierFreeShallowStairEndpoint(world, state, pos)) {
                candidates.put(pos, axis);
            }
        }
        if (candidates.isEmpty()) return Set.of();
        Set<BlockPos> selected = spacing.interval() <= 0 ? Set.of()
                : periodicPierPositions(world, planned, spacing, candidates, fixedPiers);
        for (BlockPos pos : candidates.keySet()) {
            BlockState state = planned.get(pos);
            boolean pier = selected.contains(pos);
            if (pier && isStartingPierMarker(state)) continue;
            planned.put(pos, withPeriodicPierMarker(state, pier));
        }
        return selected;
    }

    private static Set<BlockPos> periodicPierPositions(Level world, Map<BlockPos, BlockState> planned,
                                                       GeorgianWallPierSpacing spacing,
                                                       Map<BlockPos, Direction.Axis> candidates, Set<BlockPos> fixedPiers) {
        Set<BlockPos> besideFixedPier = new HashSet<>();
        for (BlockPos pier : fixedPiers) {
            besideFixedPier.addAll(connectedNeighbours(world, pier));
        }

        Set<BlockPos> selected = new HashSet<>();
        for (Map.Entry<BlockPos, Direction.Axis> entry : candidates.entrySet()) {
            BlockPos start = entry.getKey();
            Direction.Axis axis = entry.getValue();
            Direction negative = axis == Direction.Axis.X ? Direction.WEST : Direction.NORTH;
            Direction positive = negative.getOpposite();
            if (candidates.get(start.relative(negative)) == axis) {
                continue;
            }

            List<BlockPos> run = new ArrayList<>();
            BlockPos cursor = start;
            while (candidates.get(cursor) == axis) {
                run.add(cursor);
                cursor = cursor.relative(positive);
            }

            boolean beginsAtPier = fixedPiers.contains(start.relative(negative));
            boolean endsAtPier = fixedPiers.contains(cursor);
            if (endsAtPier && !beginsAtPier) {
                Collections.reverse(run);
            }
            int jointCount = (beginsAtPier ? 1 : 0) + (endsAtPier ? 1 : 0);
            boolean[] blocked = new boolean[run.size()];
            int startingPier = -1;
            for (int index = 0; index < run.size(); index++) {
                BlockPos pos = run.get(index);
                blocked[index] = besideFixedPier.contains(pos);
                if (jointCount == 0 && startingPier < 0 && isStartingPierMarker(planned.get(pos))) {
                    startingPier = index;
                }
            }
            int first = GeorgianWallConnectionPolicy.periodicPierStart(blocked, spacing.interval(), jointCount, startingPier);
            for (int index = first; index < run.size(); index += spacing.interval()) {
                if (!blocked[index]) {
                    selected.add(run.get(index));
                }
            }
        }
        return selected;
    }

    private static boolean isSlopeRunSection(BlockGetter world, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof DiagonalWallBlock
                && (GeorgianWallSlopeResolver.resolve(world, state, pos).isSlope()
                || GeorgianWallSlopeResolver.isPierFreeShallowStairEndpoint(world, state, pos));
    }

    private static GeorgianWallPierSpacing inheritedPierSpacing(LevelAccessor world, BlockPos pos, BlockState state) {
        int stored = ClusterManualLockState.getInt(world, PIER_SPACING_SCOPE, pos);
        if (stored != 0) {
            return GeorgianWallPierSpacing.fromStoredValue(stored);
        }
        for (BlockPos neighbor : spacingNeighbours(world, pos, state)) {
            if (!sameStyle(state, world.getBlockState(neighbor))) {
                continue;
            }
            int neighborStored = ClusterManualLockState.getInt(world, PIER_SPACING_SCOPE, neighbor);
            if (neighborStored != 0) {
                return GeorgianWallPierSpacing.fromStoredValue(neighborStored);
            }
        }
        return GeorgianWallPierSpacing.EVERY_4;
    }

    private static GeorgianWallPierSpacing pierSpacing(LevelAccessor world, BlockPos pos) {
        return GeorgianWallPierSpacing.fromStoredValue(
                ClusterManualLockState.getInt(world, PIER_SPACING_SCOPE, pos));
    }

    private static void setPierSpacing(Level world, BlockPos pos, GeorgianWallPierSpacing spacing) {
        ClusterManualLockState.setInt(world, PIER_SPACING_SCOPE, pos, spacing.storedValue());
    }

    private static void setPierSpacing(Level world, Set<BlockPos> positions,
                                       GeorgianWallPierSpacing spacing) {
        for (BlockPos pos : positions) {
            setPierSpacing(world, pos, spacing);
        }
    }

    private static void clearPierSpacing(LevelAccessor world, BlockPos pos) {
        if (!ClusterManualLockState.isPreservedForSwap(pos)) {
            ClusterManualLockState.clearInt(world, PIER_SPACING_SCOPE, pos);
        }
    }

    private static void scheduleWallRebuild(Level world, BlockPos pos) {
        if (ClusterRecalcSafety.isActive()) {
            return;
        }
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof DiagonalWallBlock block && world instanceof ServerLevel serverWorld) {
            serverWorld.scheduleTick(pos.immutable(), block, 1);
        }
    }

    private static List<BlockPos> spacingNeighbours(BlockGetter world, BlockPos pos, BlockState state) {
        Set<BlockPos> neighbours = new LinkedHashSet<>(planarNeighbours(pos));
        GeorgianWallOblique.addNeighbours(world, pos, neighbours, state);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            neighbours.add(pos.relative(direction).above());
            neighbours.add(pos.relative(direction).below());
        }
        return List.copyOf(neighbours);
    }

    private static void scheduleNearbyWallRebuilds(Level world, BlockPos pos, BlockState owner, boolean removed) {
        if (world.isClientSide || ClusterRecalcSafety.isActive()) {
            return;
        }
        // A two-by-one neighbour is outside vanilla's notifications. Use the
        // departing state too, since the cell can now contain a different style.
        for (int bits = GeorgianWallOblique.mask(world, pos, owner); bits != 0; bits &= bits - 1) {
            BlockPos neighbour = GeorgianWallOblique.first(bits).target(pos);
            refreshWallAt(world, neighbour);
            // Placement already schedules the entire joined component.
            if (removed) scheduleWallRebuild(world, neighbour);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            for (int distance = 1; distance <= 2; distance++) {
                for (int yOffset = -1; yOffset <= 1; yOffset++) {
                    scheduleWallRebuild(world, pos.relative(direction, distance).offset(0, yOffset, 0));
                }
            }
        }
    }

    private static void refreshSlopeNeighbours(Level world, BlockPos pos) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            for (int distance = 1; distance <= 2; distance++) {
                for (int yOffset = -1; yOffset <= 1; yOffset++) {
                    BlockPos neighbourPos = pos.relative(direction, distance).offset(0, yOffset, 0);
                    BlockState neighbour = world.getBlockState(neighbourPos);
                    if (neighbour.getBlock() instanceof DiagonalWallBlock) {
                        // An elevated wall is outside vanilla's planar wall updates.
                        // Its placement/removal may immediately turn a masonry
                        // attachment into a flight, even with no change at its base.
                        boolean repaired = !world.isClientSide && yOffset != 0 && !ClusterRecalcSafety.isActive()
                                && refreshWallAt(world, neighbourPos);
                        if (!repaired) {
                            world.sendBlockUpdated(neighbourPos, neighbour, neighbour, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    static int cardinalMask(BlockState state) {
        return cardinalMask(state.getValue(NORTH_WALL), state.getValue(EAST_WALL), state.getValue(SOUTH_WALL), state.getValue(WEST_WALL));
    }

    private static int cardinalMask(WallSide north, WallSide east, WallSide south, WallSide west) {
        return (north != WallSide.NONE ? 1 : 0) | (east != WallSide.NONE ? 2 : 0)
                | (south != WallSide.NONE ? 4 : 0) | (west != WallSide.NONE ? 8 : 0);
    }

    static int diagonalMask(BlockState state) {
        int mask = 0;
        mask |= state.getValue(NORTH_EAST) ? 1 : 0;
        mask |= state.getValue(SOUTH_EAST) ? 1 << 1 : 0;
        mask |= state.getValue(SOUTH_WEST) ? 1 << 2 : 0;
        mask |= state.getValue(NORTH_WEST) ? 1 << 3 : 0;
        return mask;
    }

    private static VoxelShape createNorthEastShape(double height) {
        return Shapes.or(
                Block.box(13.0D, 0.0D, 0.0D, 16.0D, height, 3.0D),
                Block.box(11.0D, 0.0D, 2.0D, 15.0D, height, 5.0D),
                Block.box(9.0D, 0.0D, 4.0D, 13.0D, height, 7.0D),
                Block.box(8.0D, 0.0D, 6.0D, 11.0D, height, 8.0D));
    }

    private static VoxelShape createSouthEastShape(double height) {
        return Shapes.or(
                Block.box(13.0D, 0.0D, 13.0D, 16.0D, height, 16.0D),
                Block.box(11.0D, 0.0D, 11.0D, 15.0D, height, 14.0D),
                Block.box(9.0D, 0.0D, 9.0D, 13.0D, height, 12.0D),
                Block.box(8.0D, 0.0D, 8.0D, 11.0D, height, 10.0D));
    }

    private static VoxelShape createSouthWestShape(double height) {
        return Shapes.or(
                Block.box(0.0D, 0.0D, 13.0D, 3.0D, height, 16.0D),
                Block.box(1.0D, 0.0D, 11.0D, 5.0D, height, 14.0D),
                Block.box(3.0D, 0.0D, 9.0D, 7.0D, height, 12.0D),
                Block.box(5.0D, 0.0D, 8.0D, 8.0D, height, 10.0D));
    }

    private static VoxelShape createNorthWestShape(double height) {
        return Shapes.or(
                Block.box(0.0D, 0.0D, 0.0D, 3.0D, height, 3.0D),
                Block.box(1.0D, 0.0D, 2.0D, 5.0D, height, 5.0D),
                Block.box(3.0D, 0.0D, 4.0D, 7.0D, height, 7.0D),
                Block.box(5.0D, 0.0D, 6.0D, 8.0D, height, 8.0D));
    }

}
