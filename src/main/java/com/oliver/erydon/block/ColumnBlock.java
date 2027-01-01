package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.state.ClusterManualLockState;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import java.util.LinkedHashSet;
import java.util.Set;

public class ColumnBlock extends Block implements ClusterRebuildableBlock {
    private static final String MANUAL_LOCK_SCOPE = ClusterManualLockState.COLUMN_SCOPE;

    public static final EnumProperty<ColumnPart> PART = EnumProperty.create("part", ColumnPart.class);
    public static final EnumProperty<CapitalStyle> CAPITAL = EnumProperty.create("capital", CapitalStyle.class);
    public static final EnumProperty<BaseStyle> BASE = EnumProperty.create("base", BaseStyle.class);
    // Runtime model choices: every orientation reuses the same baked child models.
    public static final EnumProperty<Orientation> CAPITAL_ORIENTATION = EnumProperty.create("capital_orientation", Orientation.class);
    public static final EnumProperty<Orientation> BASE_ORIENTATION = EnumProperty.create("base_orientation", Orientation.class);

    private static final VoxelShape BASE_SHAPE = Shapes.or(
            Shapes.box(0.0, 0.0, 0.0, 1.0, 2.0/16.0, 1.0),
            Shapes.box(0.1, 2.0/16.0, 0.1, 0.9, 6.0/16.0, 0.9),
            Shapes.box(0.15, 6.0/16.0, 0.15, 0.85, 1.0, 0.85)
    );

    // If your plinth has different collision/outline later, swap this constant.
    private static final VoxelShape PLINTH_SHAPE = BASE_SHAPE;

    private static final VoxelShape PILLAR_SHAPE =
            Shapes.box(0.15, 0.0, 0.15, 0.85, 1.0, 0.85);

    private static final VoxelShape CAPITAL_SHAPE = Shapes.or(
            Shapes.box(0.15, 0.0, 0.15, 0.85, 10.0/16.0, 0.85),
            Shapes.box(0.1, 10.0/16.0, 0.1, 0.9, 14.0/16.0, 0.9),
            Shapes.box(0.0, 14.0/16.0, 0.0, 1.0, 1.0, 1.0)
    );

    private static final VoxelShape GOTHIC_COLUMN_SHAPE = makeGothicColumnShape();
    private static final VoxelShape GOTHIC_BARE_TOP_SHAPE = makeGothicBareTopShape();

    public ColumnBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(
                this.stateDefinition.any()
                        .setValue(PART, ColumnPart.BASE)
                        .setValue(CAPITAL, CapitalStyle.GEORGIAN)
                        .setValue(BASE, BaseStyle.FULL)
                        .setValue(CAPITAL_ORIENTATION, Orientation.STRAIGHT)
                        .setValue(BASE_ORIENTATION, Orientation.STRAIGHT)
        );
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, CAPITAL, BASE, CAPITAL_ORIENTATION, BASE_ORIENTATION);
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || hit.getDirection().getAxis().isVertical()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean turn = player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()
                && player.getItemInHand(InteractionHand.OFF_HAND).isEmpty();
        if (!turn && !OptionPolicy.primary(state, player, hand)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean head = getToggleTarget(state, hit) == ColumnToggleTarget.CAPITAL;
        if (!turn && (!head && isGothicColumn(state) || state.getValue(PART) == ColumnPart.PLINTH))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer server)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        BlockPos start = head ? findTop(world, pos) : findBottom(world, pos);
        BlockState source = world.getBlockState(start);
        BlockState desired;
        if (turn) {
            boolean both = ColumnComponents.turnsTogether(source);
            var property = head || both ? CAPITAL_ORIENTATION : BASE_ORIENTATION;
            var orientation = both ? ColumnComponents.orientation(source) : source.getValue(property);
            desired = source.setValue(property, orientation.next());
            if (both) desired = desired.setValue(BASE_ORIENTATION, orientation.next());
            if (OptionPolicy.apply(server, start, source, desired))
                reportOrientation(player, both ? "orientation" : property.getName(), orientation.next());
        } else {
            desired = head ? OptionPolicy.cycle(world, start, source, CAPITAL, false) : source.cycle(BASE);
            return OptionPolicy.apply(server, start, source, desired) ? ItemInteractionResult.SUCCESS : ItemInteractionResult.FAIL;
        }
        return ItemInteractionResult.CONSUME;
    }

    public boolean applyOptions(ServerPlayer player, BlockPos pos, BlockState before, BlockState desired) {
        var world = player.serverLevel();
        BlockPos bottom = findBottom(world, pos), top = findTop(world, pos);
        for (var cell : BlockPos.betweenClosed(bottom, top)) if (!OptionPolicy.editable(player, cell)) return false;
        boolean together = ColumnComponents.turnsTogether(before);
        updateStack(before, world, bottom, top, current -> {
            if (before.getValue(CAPITAL) != desired.getValue(CAPITAL)) current = current.setValue(CAPITAL, desired.getValue(CAPITAL));
            if (before.getValue(BASE) != desired.getValue(BASE)) current = current.setValue(BASE, desired.getValue(BASE));
            if (together && (before.getValue(CAPITAL_ORIENTATION) != desired.getValue(CAPITAL_ORIENTATION)
                    || before.getValue(BASE_ORIENTATION) != desired.getValue(BASE_ORIENTATION))) {
                var next = desired.getValue(CAPITAL_ORIENTATION);
                return current.setValue(CAPITAL_ORIENTATION, next).setValue(BASE_ORIENTATION, next);
            }
            if (before.getValue(CAPITAL_ORIENTATION) != desired.getValue(CAPITAL_ORIENTATION))
                current = current.setValue(CAPITAL_ORIENTATION, desired.getValue(CAPITAL_ORIENTATION));
            if (before.getValue(BASE_ORIENTATION) != desired.getValue(BASE_ORIENTATION))
                current = current.setValue(BASE_ORIENTATION, desired.getValue(BASE_ORIENTATION));
            return current;
        });
        return true;
    }

    private static void reportOrientation(Player player, String property, Orientation next) {
        player.displayClientMessage(Component.translatable("message.erydon.column." + property,
                Component.translatable("option.erydon.column.orientation." + next.getSerializedName())), true);
    }

    protected boolean stacksWith(BlockState anchor, BlockState candidate) {
        return candidate.is(this);
    }

    private BlockPos findBottom(LevelAccessor world, BlockPos pos) {
        BlockState anchor = world.getBlockState(pos);
        BlockPos cur = pos;
        while (stacksWith(anchor, world.getBlockState(cur.below()))) {
            cur = cur.below();
        }
        return cur;
    }

    private BlockPos findTop(LevelAccessor world, BlockPos pos) {
        BlockState anchor = world.getBlockState(pos);
        BlockPos cur = pos;
        while (stacksWith(anchor, world.getBlockState(cur.above()))) {
            cur = cur.above();
        }
        return cur;
    }

    private void updateStack(BlockState anchor, LevelAccessor world, BlockPos bottom, BlockPos top,
                             java.util.function.UnaryOperator<BlockState> change) {
        for (int y = bottom.getY(); y <= top.getY(); y++) {
            BlockPos p = new BlockPos(bottom.getX(), y, bottom.getZ());
            BlockState current = world.getBlockState(p);
            if (stacksWith(anchor, current)) {
                world.setBlock(p, change.apply(current), Block.UPDATE_ALL);
            }
        }
    }

    // Placement: isolated -> PLINTH, otherwise follow normal stack rules
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();

        return placementBetween(defaultBlockState(), world.getBlockState(pos.below()),
                world.getBlockState(pos.above()), false);
    }

    protected final BlockState placementBetween(BlockState initial, BlockState below, BlockState above,
                                                boolean preferAbove) {
        boolean sameBelow = stacksWith(initial, below);
        boolean sameAbove = stacksWith(initial, above);

        BlockState placement = initial
                .setValue(PART, RecalcSelection.automaticPart(sameBelow, sameAbove));
        if (sameBelow || sameAbove) {
            BlockState neighbour = sameAbove && (preferAbove || !sameBelow) ? above : below;
            placement = placement.setValue(CAPITAL_ORIENTATION, neighbour.getValue(CAPITAL_ORIENTATION))
                    .setValue(BASE_ORIENTATION, neighbour.getValue(BASE_ORIENTATION));
        }
        return placement;
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        if (!oldState.is(this)) {
            clearManualLock(world, pos);
        }

        // Settle self based on neighbors unless this stack position is manual-locked.
        BlockState updated = recompute(state, world, pos);
        if (updated != state) {
            world.setBlock(pos, updated, Block.UPDATE_ALL);
        }
        // Promote/demote neighbors so the stack stabilizes in one tick
        updateNeighbor(world, pos.above());
        updateNeighbor(world, pos.below());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        // Recompute whenever a vertical neighbor changes (unless mode=manual)
        return dir.getAxis() == Direction.Axis.Y ? recompute(state, world, pos) : state;
    }

    // When broken/replaced, update vertical neighbors so the new top/bottom resolve correctly
    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            clearManualLock(world, pos);
            updateNeighbor(world, pos.above());
            updateNeighbor(world, pos.below());
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    private void updateNeighbor(Level world, BlockPos pos) {
        BlockState s = world.getBlockState(pos);
        if (s.is(this)) {
            BlockState ns = recompute(s, world, pos);
            if (ns != s) {
                world.setBlock(pos, ns, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
        }
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        boolean locked = isManualLocked(world, seed);
        Set<BlockPos> component = collectVerticalComponent(world, seed, locked);
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }

        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        if (locked) {
            return new ClusterRecalcResult(component, false);
        }

        for (BlockPos pos : component) {
            updateNeighbor(world, pos);
        }
        return new ClusterRecalcResult(component, true);
    }

    /** Decide PLINTH/BASE/PILLAR/CAPITAL using same-block neighbors only unless manual-locked. */
    private BlockState recompute(BlockState state, LevelAccessor world, BlockPos pos) {
        if (world instanceof Level blockWorld && blockWorld.isClientSide) {
            return state;
        }
        if (isManualLocked(world, pos)) {
            return state; // allow Debug Stick cycling to persist
        }

        boolean sameBelow = stacksWith(state, world.getBlockState(pos.below()));
        boolean sameAbove = stacksWith(state, world.getBlockState(pos.above()));

        return withRecalculatedPart(state, sameBelow, sameAbove);
    }

    static BlockState withRecalculatedPart(BlockState state, boolean sameBelow, boolean sameAbove) {
        // /erydon recalc may rebuild the structural part, but player-selected
        // capital and base options must survive unchanged.
        RecalcSelection selection = RecalcSelection.preservingOptions(
                state.getValue(CAPITAL), state.getValue(BASE), sameBelow, sameAbove);
        return state.setValue(PART, selection.part())
                .setValue(CAPITAL, selection.capital())
                .setValue(BASE, selection.base());
    }

    private VoxelShape cullingShapeFor(BlockState s) {
        if (isGothicColumn(s)) {
            if (s.getValue(PART) == ColumnPart.CAPITAL && !s.getValue(CAPITAL).hasCapital()) {
                return GOTHIC_BARE_TOP_SHAPE;
            }
            return GOTHIC_COLUMN_SHAPE;
        }

        if (s.getValue(PART) == ColumnPart.CAPITAL && !s.getValue(CAPITAL).hasCapital()) {
            return PILLAR_SHAPE;
        }

        switch (s.getValue(PART)) {
            case PLINTH: return PLINTH_SHAPE;
            case BASE: return BASE_SHAPE;
            case PILLAR: return PILLAR_SHAPE;
            case CAPITAL:
            default: return CAPITAL_SHAPE;
        }
    }

    private ColumnToggleTarget getToggleTarget(BlockState state, BlockHitResult hit) {
        if (state.getValue(PART) == ColumnPart.BASE) {
            return ColumnToggleTarget.BASE;
        }
        if (state.getValue(PART) == ColumnPart.CAPITAL) {
            return ColumnToggleTarget.CAPITAL;
        }

        double localY = hit.getLocation().y - hit.getBlockPos().getY();
        return localY <= 0.45 ? ColumnToggleTarget.BASE : ColumnToggleTarget.CAPITAL;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return authoredShape(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return authoredShape(state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return cullingShapeFor(state);
    }

    VoxelShape authoredShape(BlockState state) {
        return ArchitecturalInteractionShapes.column(state, ColumnComponents.family(state));
    }

    static boolean isDiagonal(BlockState state) {
        return ColumnComponents.orientation(state) == Orientation.DIAGONAL;
    }

    public enum ColumnPart implements StringRepresentable {
        PLINTH("plinth"),
        BASE("base"),
        PILLAR("pillar"),
        CAPITAL("capital");

        private final String name;
        ColumnPart(String n) { this.name = n; }
        @Override public String getSerializedName() { return name; }
        @Override public String toString() { return name; }
    }

    static record RecalcSelection(ColumnPart part, CapitalStyle capital, BaseStyle base) {
        static RecalcSelection preservingOptions(CapitalStyle capital, BaseStyle base,
                                                  boolean sameBelow, boolean sameAbove) {
            return new RecalcSelection(automaticPart(sameBelow, sameAbove), capital, base);
        }

        private static ColumnPart automaticPart(boolean sameBelow, boolean sameAbove) {
            if (sameAbove && sameBelow) {
                return ColumnPart.PILLAR;   // middle
            } else if (sameAbove) {
                return ColumnPart.BASE;     // bottom
            } else if (sameBelow) {
                return ColumnPart.CAPITAL;  // top
            } else {
                return ColumnPart.PLINTH;   // isolated
            }
        }
    }

    public enum CapitalStyle implements StringRepresentable {
        GEORGIAN("georgian"),
        GUILLOCHE("guilloche"),
        NARROW("narrow"),
        NONE("none");

        private final String name;
        CapitalStyle(String n) { this.name = n; }
        @Override public String getSerializedName() { return name; }
        @Override public String toString() { return name; }

        public boolean hasCapital() {
            return this != NONE;
        }

        public CapitalStyle next() {
            return next(true);
        }

        public CapitalStyle next(boolean includeNarrow) {
            return switch (this) {
                case GEORGIAN -> GUILLOCHE;
                case GUILLOCHE -> includeNarrow ? NARROW : NONE;
                case NARROW -> NONE;
                case NONE -> GEORGIAN;
            };
        }
    }

    public enum BaseStyle implements StringRepresentable {
        FULL("full"),
        NARROW("narrow");

        private final String name;
        BaseStyle(String n) { this.name = n; }
        @Override public String getSerializedName() { return name; }
        @Override public String toString() { return name; }

        public BaseStyle next() {
            return this == FULL ? NARROW : FULL;
        }
    }

    public enum Orientation implements StringRepresentable {
        STRAIGHT("straight", 0),
        DIAGONAL("diagonal", 45);

        private final String name;
        private final int degrees;

        Orientation(String name, int degrees) {
            this.name = name;
            this.degrees = degrees;
        }

        @Override public String getSerializedName() { return name; }
        @Override public String toString() { return name; }
        public int degrees() { return degrees; }
        public Orientation next() { return this == STRAIGHT ? DIAGONAL : STRAIGHT; }
    }

    private enum ColumnToggleTarget {
        BASE,
        CAPITAL
    }

    private static boolean isManualLocked(LevelAccessor world, BlockPos pos) {
        return ClusterManualLockState.isLocked(world, MANUAL_LOCK_SCOPE, pos);
    }

    private static boolean toggleManualLock(Level world, BlockPos pos) {
        return ClusterManualLockState.toggleLocked(world, MANUAL_LOCK_SCOPE, pos);
    }

    private static void clearManualLock(Level world, BlockPos pos) {
        if (ClusterManualLockState.isPreservedForSwap(pos)) {
            return;
        }
        ClusterManualLockState.clear(world, MANUAL_LOCK_SCOPE, pos);
    }

    private static boolean isCircularColumn(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("column_circular");
    }

    private static boolean isGothicColumn(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("column_gothic");
    }

    private static VoxelShape makeGothicColumnShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.109375, 0, 0.125, 0.890625, 1, 0.875));
        shape = Shapes.or(shape, Shapes.box(0.060914375, 0, 0.573493125, 0.427301875, 1, 0.939878125));
        shape = Shapes.or(shape, Shapes.box(0.572888125, 0, 0.05915125, 0.9392725, 1, 0.42553875));
        shape = Shapes.or(shape, Shapes.box(0.572888125, 0, 0.57446125, 0.9392725, 1, 0.94084875));
        shape = Shapes.or(shape, Shapes.box(0.060914375, 0, 0.060121875, 0.427301875, 1, 0.426506875));
        return shape;
    }

    private static VoxelShape makeGothicBareTopShape() {
        // Five shaft lobes from the rotated raw pillar's authored footprints.
        // Existing base/head/middle approximations remain unchanged.
        return Shapes.or(
                Shapes.box(0.1815, 0, 0.180234375, 0.81836375, 1, 0.817098125),
                Shapes.box(0.63040772, 0, 0.129699990, 0.869231931, 1, 0.368524080),
                Shapes.box(0.63040772, 0, 0.631475920, 0.869231931, 1, 0.870300010),
                Shapes.box(0.130768069, 0, 0.129699990, 0.3695925, 1, 0.368524080),
                Shapes.box(0.130768069, 0, 0.631475920, 0.3695925, 1, 0.870300010));
    }

    private Set<BlockPos> collectVerticalComponent(LevelAccessor world, BlockPos seed, boolean locked) {
        Set<BlockPos> component = new LinkedHashSet<>();
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this) || isManualLocked(world, seed) != locked) {
            return component;
        }

        BlockPos bottom = seed;
        while (true) {
            BlockPos next = bottom.below();
            BlockState nextState = ClusterRecalcSafety.getBlockState(world, next);
            if (!stacksWith(seedState, nextState) || isManualLocked(world, next) != locked) {
                break;
            }
            bottom = next;
        }

        for (BlockPos current = bottom; ; current = current.above()) {
            BlockState currentState = ClusterRecalcSafety.getBlockState(world, current);
            if (!stacksWith(seedState, currentState) || isManualLocked(world, current) != locked) {
                break;
            }
            if (!ClusterRecalcSafety.claim(current)) {
                break;
            }
            component.add(current);
        }

        return component;
    }

}
