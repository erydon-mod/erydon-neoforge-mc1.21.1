package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import com.oliver.erydon.util.ClusterRecalcSafety;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** One material ID per 2x2 circular column; all four cells share the same ID. */
public final class DoubleCircularColumnBlock extends Block implements ClusterRebuildableBlock {
    public static final IntegerProperty X = IntegerProperty.create("part_x", 0, 1);
    public static final IntegerProperty Z = IntegerProperty.create("part_z", 0, 1);
    public static final EnumProperty<Section> SECTION = EnumProperty.create("section", Section.class);
    public static final EnumProperty<ColumnBlock.CapitalStyle> CAPITAL = ColumnBlock.CAPITAL;
    public static final EnumProperty<ColumnBlock.BaseStyle> BASE = ColumnBlock.BASE;

    public DoubleCircularColumnBlock(Properties settings) {
        super(settings.dynamicShape());
        registerDefaultState(getStateDefinition().any()
                .setValue(X, 0).setValue(Z, 0).setValue(SECTION, Section.BASE_LOWER)
                .setValue(CAPITAL, ColumnBlock.CapitalStyle.GEORGIAN)
                .setValue(BASE, ColumnBlock.BaseStyle.FULL));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(X, Z, SECTION, CAPITAL, BASE);
    }

    public enum Section implements StringRepresentable {
        BASE_LOWER("base_lower"), BASE_UPPER("base_upper"), SHAFT("shaft"),
        CAPITAL_LOWER("capital_lower"), CAPITAL_UPPER("capital_upper");
        private final String id;
        Section(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }
    }

    /** The block cells that form the selected physical section in building tools. */
    public static List<BlockPos> selectionCells(BlockGetter world, BlockPos hit) {
        BlockState state = world.getBlockState(hit);
        if (!(state.getBlock() instanceof DoubleCircularColumnBlock block)) return List.of();
        BlockPos anchor = hit.offset(-state.getValue(X), 0, -state.getValue(Z));
        // Axiom can select immediately after paste, before deferred repair updates
        // the stored labels. Use the same bounded physical resolver as repair.
        Section section = block.resolvedSection(world, anchor);
        if (section == null) return List.of();
        int lowerY = switch (section) {
            case BASE_UPPER, CAPITAL_UPPER -> -1;
            default -> 0;
        };
        int upperY = switch (section) {
            case BASE_LOWER, CAPITAL_LOWER -> 1;
            default -> 0;
        };
        List<BlockPos> cells = new ArrayList<>(8);
        for (int dy = lowerY; dy <= upperY; dy++) {
            Section expected = switch (section) {
                case BASE_LOWER, BASE_UPPER -> dy == lowerY ? Section.BASE_LOWER : Section.BASE_UPPER;
                case CAPITAL_LOWER, CAPITAL_UPPER -> dy == lowerY ? Section.CAPITAL_LOWER : Section.CAPITAL_UPPER;
                case SHAFT -> Section.SHAFT;
            };
            if (block.resolvedSection(world, anchor.above(dy)) != expected) continue;
            for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
                BlockPos cell = anchor.offset(dx, dy, dz);
                BlockState part = world.getBlockState(cell);
                if (part.is(state.getBlock()) && part.getValue(X) == dx && part.getValue(Z) == dz) cells.add(cell);
            }
        }
        return cells;
    }

    @Override public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis().isVertical())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer server)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean base = switch (state.getValue(SECTION)) {
            case BASE_LOWER, BASE_UPPER -> true;
            case CAPITAL_LOWER, CAPITAL_UPPER -> false;
            case SHAFT -> hit.getLocation().y - pos.getY() <= .45;
        };
        return OptionPolicy.apply(server, pos, state, base ? state.cycle(BASE) : state.cycle(CAPITAL))
                ? ItemInteractionResult.SUCCESS : ItemInteractionResult.FAIL;
    }

    public boolean applyOptions(ServerPlayer player, BlockPos pos, BlockState before, BlockState desired) {
        var world = player.serverLevel();
        BlockPos corner = anchor(before, pos);
        Set<BlockPos> members = new LinkedHashSet<>();
        for (Direction direction : new Direction[]{Direction.DOWN, Direction.UP}) {
            var layer = direction == Direction.DOWN ? corner : corner.above();
            while (!world.isOutsideBuildHeight(layer)) {
                BlockState row = layerState(world, layer);
                if (row == null) return false;
                if (!row.is(this)) break;
                for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                    var cell = layer.offset(x, 0, z);
                    if (belongsToLayer(world.getBlockState(cell), x, z)) members.add(cell);
                }
                layer = layer.relative(direction);
            }
        }
        if (!OptionPolicy.editable(player, members)) return false;
        for (var cell : members) {
            var current = world.getBlockState(cell);
            var next = current;
            if (before.getValue(BASE) != desired.getValue(BASE)) next = next.setValue(BASE, desired.getValue(BASE));
            if (before.getValue(CAPITAL) != desired.getValue(CAPITAL)) next = next.setValue(CAPITAL, desired.getValue(CAPITAL));
            if (next != current) world.setBlock(cell, next, Block.UPDATE_CLIENTS);
        }
        return true;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level world = context.getLevel();
        BlockState below = world.getBlockState(pos.below());
        int x = below.is(this) ? below.getValue(X) : 0;
        int z = below.is(this) ? below.getValue(Z) : 0;
        BlockPos anchor = pos.offset(-x, 0, -z);
        int height = below.is(this) ? 1 : 4;
        if (!ColumnPlacementArea.isClear(anchor, height, cell ->
                !world.isOutsideBuildHeight(cell) && world.getWorldBorder().isWithinBounds(cell)
                        && world.getBlockState(cell).isAir())) return null;
        BlockState placed = defaultBlockState().setValue(X, x).setValue(Z, z);
        return below.is(this) ? placed.setValue(BASE, below.getValue(BASE)).setValue(CAPITAL, below.getValue(CAPITAL)) : placed;
    }

    @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state,
                                   @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (world.isClientSide) return;
        BlockPos anchor = pos.offset(-state.getValue(X), 0, -state.getValue(Z));
        boolean extension = world.getBlockState(anchor.below()).is(this);
        int height = extension ? 1 : 4;
        // The primary cell is already placed. Recheck the other cells before changing any of them.
        if (!ColumnPlacementArea.isClear(anchor, height, cell ->
                cell.equals(pos) || (!world.isOutsideBuildHeight(cell)
                        && world.getWorldBorder().isWithinBounds(cell) && world.getBlockState(cell).isAir()))) {
            world.removeBlock(pos, false);
            return;
        }
        for (int y = 0; y < height; y++) for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
            BlockPos cell = anchor.offset(dx, y, dz);
            if (cell.equals(pos)) continue;
            world.setBlock(cell, defaultBlockState().setValue(X, dx).setValue(Z, dz)
                    .setValue(BASE, state.getValue(BASE)).setValue(CAPITAL, state.getValue(CAPITAL)), Block.UPDATE_ALL);
        }
        // Settle only the changed end of the column, after all placement cells exist.
        Map<BlockPos, BlockState> updates = new LinkedHashMap<>();
        for (int dy = -3; dy <= 3; dy++) {
            planLayer(world, anchor.above(dy), updates);
        }
        applyUpdates(world, updates);
    }

    private static BlockPos anchor(BlockState state, BlockPos pos) {
        return pos.offset(-state.getValue(X), 0, -state.getValue(Z));
    }

    private boolean belongsToLayer(BlockState state, int x, int z) {
        return state != null && state.is(this) && state.getValue(X) == x && state.getValue(Z) == z;
    }

    private static BlockState loadedState(BlockGetter view, BlockPos pos) {
        if (view instanceof Level world) {
            if (world.isOutsideBuildHeight(pos)) return Blocks.AIR.defaultBlockState();
            if (!world.hasChunkAt(pos)) return null;
        }
        return ClusterRecalcSafety.getBlockState(view, pos);
    }

    /** A missing corner must not cause an adjacent column to become this column's anchor. */
    BlockState layerState(BlockGetter view, BlockPos origin) {
        return layerState(view, origin, false);
    }

    private BlockState layerState(BlockGetter view, BlockPos origin, boolean requireComplete) {
        BlockState member = Blocks.AIR.defaultBlockState();
        boolean complete = true;
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            BlockState state = loadedState(view, origin.offset(x, 0, z));
            if (state == null) return null;
            if (belongsToLayer(state, x, z)) {
                if (!member.is(this)) member = state;
            } else complete = false;
        }
        return requireComplete && !complete ? Blocks.AIR.defaultBlockState() : member;
    }

    /** Three layers each way suffice to identify both two-high ends; no full-height scan. */
    Section resolvedSection(BlockGetter view, BlockPos origin) {
        BlockState current = layerState(view, origin, true);
        if (current == null) return null;
        if (!current.is(this)) {
            // Keep deliberately removed cells empty. Surviving quarters are an
            // incomplete shaft layer, not a complete decorative section or bridge.
            BlockState partial = layerState(view, origin);
            return partial != null && partial.is(this) ? Section.SHAFT : null;
        }
        int below = 0, above = 0;
        BlockState belowState = null, aboveState = null;
        for (int distance = 1; distance <= 3; distance++) {
            BlockState next = layerState(view, origin.below(distance), true);
            if (next == null) return null;
            if (!next.is(this)) break;
            if (distance == 1) belowState = next;
            below++;
        }
        for (int distance = 1; distance <= 3; distance++) {
            BlockState next = layerState(view, origin.above(distance), true);
            if (next == null) return null;
            if (!next.is(this)) break;
            if (distance == 1) aboveState = next;
            above++;
        }
        if (below + above + 1 >= 4) {
            if (below == 0) return Section.BASE_LOWER;
            if (below == 1) return Section.BASE_UPPER;
            if (above == 0) return Section.CAPITAL_UPPER;
            if (above == 1) return Section.CAPITAL_LOWER;
            return Section.SHAFT;
        }
        // Moving a whole base/capital or an individual shaft must preserve that section.
        // Short remnants cannot fit both ends: keep complete pairs, demote orphan halves.
        return switch (current.getValue(SECTION)) {
            case BASE_LOWER -> aboveState != null && aboveState.getValue(SECTION) == Section.BASE_UPPER
                    ? Section.BASE_LOWER : Section.SHAFT;
            case BASE_UPPER -> belowState != null && belowState.getValue(SECTION) == Section.BASE_LOWER
                    ? Section.BASE_UPPER : Section.SHAFT;
            case CAPITAL_LOWER -> aboveState != null && aboveState.getValue(SECTION) == Section.CAPITAL_UPPER
                    ? Section.CAPITAL_LOWER : Section.SHAFT;
            case CAPITAL_UPPER -> belowState != null && belowState.getValue(SECTION) == Section.CAPITAL_LOWER
                    ? Section.CAPITAL_UPPER : Section.SHAFT;
            case SHAFT -> Section.SHAFT;
        };
    }

    void planLayer(BlockGetter view, BlockPos origin, Map<BlockPos, BlockState> updates) {
        Section section = resolvedSection(view, origin);
        if (section == null) return;
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            BlockPos cell = origin.offset(x, 0, z);
            BlockState state = loadedState(view, cell);
            if (belongsToLayer(state, x, z) && state.getValue(SECTION) != section)
                updates.put(cell, state.setValue(SECTION, section));
        }
    }

    private void applyUpdates(Level world, Map<BlockPos, BlockState> updates) {
        updates.forEach((pos, state) -> world.setBlock(pos, state, Block.UPDATE_CLIENTS));
    }

    private void queueNearbyLayers(Level world, BlockPos origin) {
        if (world.isClientSide) return;
        for (int dy = -3; dy <= 3; dy++) {
            BlockPos layer = origin.above(dy);
            BlockState state = layerState(world, layer);
            if (state == null || !state.is(this)) continue;
            // Schedule on a cell that exists, including columns with a missing north-west corner.
            world.scheduleTick(layer.offset(state.getValue(X), 0, state.getValue(Z)), this, 1);
        }
    }

    @Override public void onPlace(BlockState state, Level world, BlockPos pos,
                                        BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (!oldState.is(this) || oldState.getValue(X) != state.getValue(X) || oldState.getValue(Z) != state.getValue(Z))
            queueNearbyLayers(world, anchor(state, pos));
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos,
                                           BlockState replacement, boolean moved) {
        super.onRemove(state, world, pos, replacement, moved);
        if (!replacement.is(this) || replacement.getValue(X) != state.getValue(X) || replacement.getValue(Z) != state.getValue(Z))
            queueNearbyLayers(world, anchor(state, pos));
    }

    @Override public BlockState updateShape(BlockState state, Direction direction,
            BlockState neighbour, LevelAccessor access, BlockPos pos, BlockPos neighbourPos) {
        if (direction.getAxis() == Direction.Axis.Y && access instanceof Level world)
            queueNearbyLayers(world, anchor(state, pos));
        return state;
    }

    @Override public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        Map<BlockPos, BlockState> updates = new LinkedHashMap<>();
        planLayer(world, anchor(state, pos), updates);
        applyUpdates(world, updates);
    }

    @Override public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = loadedState(world, seed);
        if (seedState == null || !seedState.is(this)) return ClusterRecalcResult.none();
        BlockPos origin = anchor(seedState, seed);
        Set<BlockPos> members = new LinkedHashSet<>();
        Set<BlockPos> layers = new LinkedHashSet<>();
        for (Direction direction : new Direction[]{Direction.DOWN, Direction.UP}) {
            BlockPos layer = direction == Direction.DOWN ? origin : origin.above();
            while (true) {
                BlockState row = layerState(world, layer);
                if (row == null) return unloadedResult(world, origin);
                if (!row.is(this)) break;
                layers.add(layer);
                for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                    BlockPos cell = layer.offset(x, 0, z);
                    if (belongsToLayer(loadedState(world, cell), x, z)) {
                        if (members.size() >= ClusterRecalcSafety.MAX_CLUSTER_BLOCKS || !ClusterRecalcSafety.claim(cell))
                            return new ClusterRecalcResult(members, RecalcStatus.TOO_LARGE);
                        members.add(cell);
                    }
                }
                layer = layer.relative(direction);
            }
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(members);
        if (unsafe != null) return unsafe;
        Map<BlockPos, BlockState> updates = new LinkedHashMap<>();
        for (BlockPos layer : layers) {
            if (resolvedSection(world, layer) == null)
                return new ClusterRecalcResult(members, RecalcStatus.UNLOADED_EDGE);
            planLayer(world, layer, updates);
        }
        applyUpdates(world, updates);
        return new ClusterRecalcResult(members, true);
    }

    private ClusterRecalcResult unloadedResult(Level world, BlockPos origin) {
        // A completely preflighted row is unavailable, but the command must still
        // report the loaded pieces once rather than discard an empty result.
        Set<BlockPos> loadedMembers = new LinkedHashSet<>();
        for (Direction direction : new Direction[]{Direction.DOWN, Direction.UP}) {
            BlockPos layer = direction == Direction.DOWN ? origin : origin.above();
            while (true) {
                boolean found = false;
                for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                    BlockPos cell = layer.offset(x, 0, z);
                    if (belongsToLayer(loadedState(world, cell), x, z)) {
                        found = true;
                        if (loadedMembers.size() >= ClusterRecalcSafety.MAX_CLUSTER_BLOCKS)
                            return new ClusterRecalcResult(loadedMembers, RecalcStatus.UNLOADED_EDGE);
                        loadedMembers.add(cell);
                    }
                }
                if (!found) break;
                layer = layer.relative(direction);
            }
        }
        return new ClusterRecalcResult(loadedMembers, RecalcStatus.UNLOADED_EDGE);
    }

    @Override public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide) {
            // Snapshot before removing anything. Breaking and Axiom use the same section.
            // Tool edits never cascade through onBreak; they settle after the edit batch.
            for (BlockPos cell : selectionCells(world, pos))
                if (!cell.equals(pos)) world.removeBlock(cell, false);
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getCollisionShape(state, world, pos, context);
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return ArchitecturalInteractionShapes.largeColumn(state);
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        int x = state.getValue(X), z = state.getValue(Z);
        return switch (rotation) {
            case CLOCKWISE_90 -> state.setValue(X, 1 - z).setValue(Z, x);
            case CLOCKWISE_180 -> state.setValue(X, 1 - x).setValue(Z, 1 - z);
            case COUNTERCLOCKWISE_90 -> state.setValue(X, z).setValue(Z, 1 - x);
            default -> state;
        };
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return switch (mirror) {
            case LEFT_RIGHT -> state.setValue(Z, 1 - state.getValue(Z));
            case FRONT_BACK -> state.setValue(X, 1 - state.getValue(X));
            default -> state;
        };
    }
}
