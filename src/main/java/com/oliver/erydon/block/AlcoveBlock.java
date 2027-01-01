package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.state.ClusterManualLockState;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.LevelAccessor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Queue;
import java.util.Set;

public class AlcoveBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock, ClusterRebuildableBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends AlcoveBlock> codec() {
        return simpleCodec(settings -> new AlcoveBlock(settings, maxClusterWidth, geometryProfile));
    }

    private static final String SPAN_OVERRIDE_SCOPE = ClusterManualLockState.ALCOVE_SCOPE + "_span";
    private static final String WIDTH_OVERRIDE_SCOPE = ClusterManualLockState.ALCOVE_SCOPE + "_width";

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<AlcovePart> PART = EnumProperty.create("part", AlcovePart.class);
    public static final EnumProperty<AlcoveSpan> SPAN = EnumProperty.create("span", AlcoveSpan.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape[] SHAPES = new VoxelShape[GeometryProfile.values().length * AlcovePart.values().length * AlcoveSpan.values().length * 4];
    private static final boolean CACHE_GEORGIAN_OUTLINES = Boolean.getBoolean("erydon.perf.georgian_alcove_outline_cache");
    private static final ThreadLocal<Boolean> SYNCING = ThreadLocal.withInitial(() -> false);
    private final int maxClusterWidth;
    private final GeometryProfile geometryProfile;

    public AlcoveBlock(Properties settings, int maxClusterWidth, boolean gothic) {
        this(settings, maxClusterWidth, gothic ? GeometryProfile.GOTHIC : GeometryProfile.MODERN);
    }

    public AlcoveBlock(Properties settings, int maxClusterWidth, GeometryProfile geometryProfile) {
        super(settings);
        if (maxClusterWidth != 2 && maxClusterWidth != 3) {
            throw new IllegalArgumentException("Alcove maxClusterWidth must be 2 or 3");
        }
        this.maxClusterWidth = maxClusterWidth;
        this.geometryProfile = java.util.Objects.requireNonNull(geometryProfile, "geometryProfile");
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.SOUTH)
                .setValue(PART, AlcovePart.SINGLE)
                .setValue(SPAN, AlcoveSpan.SINGLE)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, SPAN, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Direction facing = inheritedFacing(world, pos, ctx.getHorizontalDirection().getOpposite());
        FluidState fluid = world.getFluidState(pos);

        return recompute(this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER), world, pos);
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world.isClientSide || isSyncing() || oldState.is(this)) {
            return;
        }
        updateClusterAround(world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, world, pos, newState, moved);
        boolean sameBlock = state.is(newState.getBlock());
        if (!world.isClientSide && !sameBlock && !isSyncing()) {
            clearSpanOverride(world, pos);
            clearWidthOverride(world, pos);
            updateClustersNearRemovedBlock(world, pos, state.getValue(FACING));
        }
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
        return recompute(state, world, pos);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) {
            return state;
        }
        // A reflection reverses left/right relative to the new facing on either
        // horizontal axis. Axiom previews and places these states without reflow.
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(SPAN, state.getValue(SPAN).mirrored());
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis() != state.getValue(FACING).getAxis())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && changeWidth(server, pos, true, false)
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }

    public boolean changeWidth(ServerPlayer player, BlockPos pos, boolean update, boolean reverse) {
        var world = player.serverLevel();
        return ClusterRecalcSafety.run(world, () -> {
            var component = collectComponent(world, pos, world.getBlockState(pos).getValue(FACING));
            if (!OptionPolicy.editable(player, component)) return false;
            var width = inferWidthOverride(world, component);
            if (update) {
                width = width.next(reverse, maxClusterWidth);
                applyWidthOverride(world, component, width);
                recalcCluster(world, pos);
            }
            player.displayClientMessage(Component.translatable(update ? "item.minecraft.debug_stick.update"
                    : "item.minecraft.debug_stick.select", "width", width.debugLabel()), true);
            return true;
        });
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Set<BlockPos> component = collectComponent(world, seed, seedState.getValue(FACING));
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        boolean changed = false;
        boolean started = beginSync();
        try {
            synchronizeWidthOverride(world, component);
            for (BlockPos pos : component) {
                BlockState state = world.getBlockState(pos);
                BlockState updated = recompute(state, world, pos);
                if (!updated.equals(state)) {
                    world.setBlock(pos, updated, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
                    changed = true;
                }
            }
        } finally {
            endSync(started);
        }
        return new ClusterRecalcResult(component, changed || ClusterRecalcSafety.isActive());
    }

    private static Direction inheritedFacing(LevelAccessor world, BlockPos pos, Direction fallback) {
        BlockState below = loadedState(world, pos.below());
        if (below.getBlock() instanceof AlcoveBlock && below.hasProperty(FACING)) {
            return below.getValue(FACING);
        }
        BlockState above = loadedState(world, pos.above());
        if (above.getBlock() instanceof AlcoveBlock && above.hasProperty(FACING)) {
            return above.getValue(FACING);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockState side = loadedState(world, pos.relative(direction));
            if (side.getBlock() instanceof AlcoveBlock && side.hasProperty(FACING)) {
                Direction sideFacing = side.getValue(FACING);
                if (direction == frontLeftDirection(sideFacing) || direction == frontRightDirection(sideFacing)) {
                    return sideFacing;
                }
            }
        }
        return fallback;
    }

    private void updateClusterAround(Level world, BlockPos pos) {
        boolean started = beginSync();
        try {
            updateComponent(world, pos);
        } finally {
            endSync(started);
        }
    }

    private void updateClustersNearRemovedBlock(Level world, BlockPos pos, Direction facing) {
        boolean started = beginSync();
        try {
            updateComponent(world, pos.above());
            updateComponent(world, pos.below());
            updateComponent(world, pos.relative(frontLeftDirection(facing)));
            updateComponent(world, pos.relative(frontRightDirection(facing)));
        } finally {
            endSync(started);
        }
    }

    private void updateComponent(Level world, BlockPos seed) {
        BlockState state = world.getBlockState(seed);
        if (!state.is(this)) {
            return;
        }

        Set<BlockPos> component = collectComponent(world, seed, state.getValue(FACING));
        synchronizeWidthOverride(world, component);
        for (BlockPos componentPos : component) {
            BlockState componentState = world.getBlockState(componentPos);
            BlockState updated = recompute(componentState, world, componentPos);
            if (!updated.equals(componentState)) {
                world.setBlock(componentPos, updated, Block.UPDATE_ALL);
            }
        }
    }

    private BlockState recompute(BlockState state, LevelAccessor world, BlockPos pos) {
        if (world instanceof Level blockWorld && blockWorld.isClientSide) {
            return state;
        }

        Direction facing = state.getValue(FACING);
        boolean sameBelow = sameClusterBlock(loadedState(world, pos.below()), facing);
        boolean sameAbove = sameClusterBlock(loadedState(world, pos.above()), facing);

        AlcovePart part;
        if (sameBelow && sameAbove) {
            part = AlcovePart.MIDDLE;
        } else if (sameAbove) {
            part = AlcovePart.BASE;
        } else if (sameBelow) {
            part = AlcovePart.TOP;
        } else {
            part = AlcovePart.SINGLE;
        }

        AlcoveClusterWidth widthOverride = getWidthOverride(world, pos);
        AlcoveSpan span;
        if (widthOverride != AlcoveClusterWidth.AUTO) {
            span = automaticSpan(world, pos, facing, widthOverride.effectiveMaxWidth(maxClusterWidth));
        } else {
            span = getSpanOverride(world, pos);
            if (span == null || (maxClusterWidth < 3 && span.isTriple())) {
                span = automaticSpan(world, pos, facing, maxClusterWidth);
            }
        }
        return state.setValue(PART, part).setValue(SPAN, span);
    }

    private AlcoveSpan automaticSpan(LevelAccessor world, BlockPos pos, Direction facing, int partitionWidth) {
        Direction leftDirection = frontLeftDirection(facing);
        Direction rightDirection = frontRightDirection(facing);
        int blocksToLeft = contiguousCount(world, pos, leftDirection, facing);
        int blocksToRight = contiguousCount(world, pos, rightDirection, facing);
        AlcoveRunPartition.Segment segment = AlcoveRunPartition.segmentAt(
                blocksToLeft + 1 + blocksToRight,
                blocksToLeft,
                partitionWidth);
        return switch (segment.width()) {
            case 1 -> AlcoveSpan.SINGLE;
            case 2 -> segment.index() == 0 ? AlcoveSpan.LEFT : AlcoveSpan.RIGHT;
            case 3 -> switch (segment.index()) {
                case 0 -> AlcoveSpan.TRIPLE_LEFT;
                case 1 -> AlcoveSpan.TRIPLE_CENTER;
                default -> AlcoveSpan.TRIPLE_RIGHT;
            };
            default -> throw new IllegalStateException("Unsupported alcove segment width: " + segment.width());
        };
    }

    private int contiguousCount(LevelAccessor world, BlockPos origin, Direction direction, Direction facing) {
        int count = 0;
        BlockPos.MutableBlockPos cursor = origin.mutable();
        while (sameClusterBlock(loadedState(world, cursor.move(direction)), facing)) {
            count++;
        }
        return count;
    }

    private boolean sameClusterBlock(BlockState state, Direction facing) {
        return state.is(this) && state.hasProperty(FACING) && state.getValue(FACING) == facing;
    }

    private Set<BlockPos> collectComponent(LevelAccessor world, BlockPos seed, Direction facing) {
        Set<BlockPos> component = new LinkedHashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        queue.add(seed);

        while (!queue.isEmpty()) {
            BlockPos current = queue.remove();
            if (component.contains(current)
                    || !sameClusterBlock(loadedState(world, current), facing)) {
                continue;
            }
            if (!ClusterRecalcSafety.claim(current)) {
                break;
            }
            component.add(current);
            queue.add(current.above());
            queue.add(current.below());
            queue.add(current.relative(frontLeftDirection(facing)));
            queue.add(current.relative(frontRightDirection(facing)));
        }
        return component;
    }

    static Direction frontLeftDirection(Direction facing) {
        return facing.getClockWise();
    }

    static Direction frontRightDirection(Direction facing) {
        return facing.getCounterClockWise();
    }

    private static BlockState loadedState(LevelAccessor world, BlockPos pos) {
        if (world instanceof Level blockWorld && !blockWorld.hasChunkAt(pos)) {
            return Blocks.VOID_AIR.defaultBlockState();
        }
        return ClusterRecalcSafety.getBlockState(world, pos);
    }

    private static boolean beginSync() {
        if (SYNCING.get()) {
            return false;
        }
        SYNCING.set(true);
        return true;
    }

    private static void endSync(boolean started) {
        if (started) {
            SYNCING.set(false);
        }
    }

    private static boolean isSyncing() {
        return SYNCING.get();
    }

    private static void applyWidthOverride(Level world,
                                           Set<BlockPos> component,
                                           AlcoveClusterWidth width) {
        for (BlockPos componentPos : component) {
            clearSpanOverride(world, componentPos);
            setWidthOverride(world, componentPos, width);
        }
    }

    private static void synchronizeWidthOverride(Level world, Set<BlockPos> component) {
        AlcoveClusterWidth width = inferWidthOverride(world, component);
        for (BlockPos componentPos : component) {
            setWidthOverride(world, componentPos, width);
        }
    }

    private static AlcoveClusterWidth inferWidthOverride(LevelAccessor world, Set<BlockPos> component) {
        int[] counts = new int[AlcoveClusterWidth.values().length];
        for (BlockPos componentPos : component) {
            AlcoveClusterWidth width = getWidthOverride(world, componentPos);
            if (width != AlcoveClusterWidth.AUTO) {
                counts[width.ordinal()]++;
            }
        }

        AlcoveClusterWidth selected = AlcoveClusterWidth.AUTO;
        int selectedCount = 0;
        for (AlcoveClusterWidth width : AlcoveClusterWidth.values()) {
            if (counts[width.ordinal()] > selectedCount) {
                selected = width;
                selectedCount = counts[width.ordinal()];
            }
        }
        return selected;
    }

    private static void setWidthOverride(Level world, BlockPos pos, AlcoveClusterWidth width) {
        ClusterManualLockState.setInt(world, WIDTH_OVERRIDE_SCOPE, pos, width.storedValue());
    }

    private static void clearWidthOverride(LevelAccessor world, BlockPos pos) {
        if (ClusterManualLockState.isPreservedForSwap(pos)) {
            return;
        }
        ClusterManualLockState.clearInt(world, WIDTH_OVERRIDE_SCOPE, pos);
    }

    private static AlcoveClusterWidth getWidthOverride(LevelAccessor world, BlockPos pos) {
        return AlcoveClusterWidth.fromStoredValue(
                ClusterManualLockState.getInt(world, WIDTH_OVERRIDE_SCOPE, pos));
    }

    private static void setSpanOverride(Level world, BlockPos pos, AlcoveSpan span) {
        ClusterManualLockState.setInt(world, SPAN_OVERRIDE_SCOPE, pos, span.storedValue());
    }

    private static void clearSpanOverride(LevelAccessor world, BlockPos pos) {
        if (ClusterManualLockState.isPreservedForSwap(pos)) {
            return;
        }
        ClusterManualLockState.clearInt(world, SPAN_OVERRIDE_SCOPE, pos);
    }

    private static AlcoveSpan getSpanOverride(LevelAccessor world, BlockPos pos) {
        return AlcoveSpan.fromStoredValue(ClusterManualLockState.getInt(world, SPAN_OVERRIDE_SCOPE, pos));
    }

    VoxelShape getShape(BlockState state) {
        return ArchitecturalInteractionShapes.alcove(state, geometryProfile);
    }

    boolean mayProjectDiagonally() {
        return geometryProfile != GeometryProfile.MODERN;
    }

    boolean hasGeorgianCrest(BlockState state) {
        return geometryProfile == GeometryProfile.GEORGIAN
                && (state.getValue(PART) == AlcovePart.SINGLE || state.getValue(PART) == AlcovePart.TOP);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        if (geometryProfile == GeometryProfile.ROMANESQUE || geometryProfile == GeometryProfile.BYZANTINE) {
            return getShape(state);
        }
        // Preserve the established rendering occlusion separately from player interaction.
        AlcovePart part = state.getValue(PART);
        AlcoveSpan span = state.getValue(SPAN);
        int turns = turnsFromSouth(state.getValue(FACING));
        int index = (geometryProfile.ordinal() * AlcovePart.values().length * AlcoveSpan.values().length
                + part.ordinal() * AlcoveSpan.values().length + span.ordinal()) * 4 + turns;
        VoxelShape shape = SHAPES[index];
        if (shape == null) {
            if (geometryProfile == GeometryProfile.GEORGIAN) {
                return georgianShape(part, span, index - turns, turns);
            }
            VoxelShape south = makeSouthShape(part, span, geometryProfile == GeometryProfile.GOTHIC);
            shape = rotateShapeY(south, turns).optimize();
            SHAPES[index] = shape;
        }
        return shape;
    }

    private static VoxelShape georgianShape(AlcovePart part, AlcoveSpan span, int southIndex, int turns) {
        if (SHAPES[southIndex] == null) {
            var boxes = new ArrayList<double[]>();
            for (var box : makeSouthShape(part, span, false).toAabbs()) {
                boxes.add(new double[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ});
            }
            for (var box : GeorgianAlcoveInteractionShapes.details(part, span).toAabbs()) {
                boxes.add(new double[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ});
            }
            SHAPES[southIndex] = AlcoveVoxelShapes.fromBoxes(boxes, CACHE_GEORGIAN_OUTLINES);
        }
        for (int turn = 1; turn <= turns; turn++) {
            if (SHAPES[southIndex + turn] == null) {
                SHAPES[southIndex + turn] = rotateShape90Y(SHAPES[southIndex + turn - 1], CACHE_GEORGIAN_OUTLINES);
            }
        }
        return SHAPES[southIndex + turns];
    }

    private static VoxelShape makeSouthShape(AlcovePart part, AlcoveSpan span, boolean gothic) {
        double minX = switch (span) {
            case RIGHT, TRIPLE_CENTER -> -16.0;
            case TRIPLE_RIGHT -> -32.0;
            default -> 0.0;
        };
        double maxX = switch (span) {
            case LEFT, TRIPLE_CENTER -> 32.0;
            case TRIPLE_LEFT -> 48.0;
            default -> 16.0;
        };

        boolean doubleWidth = span == AlcoveSpan.LEFT || span == AlcoveSpan.RIGHT;
        double leftWall = doubleWidth ? (gothic ? 1.573 : 1.3) : 0.6148;
        double rightWall = doubleWidth ? (gothic ? 1.573 : 1.3) : 0.64147;
        VoxelShape shape = Shapes.or(
                cuboidUnits(minX, 0.0, 0.0, maxX, 16.0, 0.125),
                cuboidUnits(minX + 0.0467, 0.0, 6.58509, maxX - 0.0479, 16.0, 6.60389),
                cuboidUnits(minX, 0.0, 0.03978, minX + leftWall, 16.0, 16.0),
                cuboidUnits(maxX - rightWall, 0.0, 0.05984, maxX, 16.0, 16.0));

        if (part == AlcovePart.SINGLE || part == AlcovePart.TOP) {
            shape = Shapes.or(shape, cuboidUnits(minX, 14.976, 0.0, maxX, 16.0, 16.0));
        }
        return shape;
    }

    private static VoxelShape cuboidUnits(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return Shapes.box(minX / 16.0, minY / 16.0, minZ / 16.0, maxX / 16.0, maxY / 16.0, maxZ / 16.0);
    }

    private static int turnsFromSouth(Direction facing) {
        return switch (facing) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    private static VoxelShape rotateShapeY(VoxelShape shape, int turns) {
        VoxelShape rotated = shape;
        for (int i = 0; i < turns; i++) {
            rotated = rotateShape90Y(rotated, false);
        }
        return rotated;
    }

    private static VoxelShape rotateShape90Y(VoxelShape shape, boolean cacheOutline) {
        var boxes = new ArrayList<double[]>();
        for (var box : shape.toAabbs()) {
            boxes.add(new double[]{1.0 - box.maxZ, box.minY, box.minX,
                    1.0 - box.minZ, box.maxY, box.maxX});
        }
        return AlcoveVoxelShapes.fromBoxes(boxes, cacheOutline);
    }

    public enum GeometryProfile {
        MODERN,
        GOTHIC,
        GEORGIAN,
        ROMANESQUE,
        BYZANTINE
    }

    public enum AlcovePart implements StringRepresentable {
        SINGLE("single"),
        BASE("base"),
        MIDDLE("middle"),
        TOP("top");

        private final String name;

        AlcovePart(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public enum AlcoveSpan implements StringRepresentable {
        SINGLE("single"),
        LEFT("left"),
        RIGHT("right"),
        TRIPLE_LEFT("triple_left"),
        TRIPLE_CENTER("triple_center"),
        TRIPLE_RIGHT("triple_right");

        private final String name;

        AlcoveSpan(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }

        public boolean isTriple() {
            return this == TRIPLE_LEFT || this == TRIPLE_CENTER || this == TRIPLE_RIGHT;
        }

        public static AlcoveSpan fromStoredValue(int value) {
            return switch (value) {
                case 1 -> SINGLE;
                case 2 -> LEFT;
                case 3 -> RIGHT;
                case 4 -> TRIPLE_LEFT;
                case 5 -> TRIPLE_CENTER;
                case 6 -> TRIPLE_RIGHT;
                default -> null;
            };
        }

        public int storedValue() {
            return switch (this) {
                case SINGLE -> 1;
                case LEFT -> 2;
                case RIGHT -> 3;
                case TRIPLE_LEFT -> 4;
                case TRIPLE_CENTER -> 5;
                case TRIPLE_RIGHT -> 6;
            };
        }

        public AlcoveSpan mirrored() {
            return switch (this) {
                case LEFT -> RIGHT;
                case RIGHT -> LEFT;
                case TRIPLE_LEFT -> TRIPLE_RIGHT;
                case TRIPLE_RIGHT -> TRIPLE_LEFT;
                case SINGLE, TRIPLE_CENTER -> this;
            };
        }
    }

    public enum AlcoveClusterWidth implements StringRepresentable {
        AUTO("auto", 0),
        SINGLE("single", 1),
        DOUBLE("double", 2),
        TRIPLE("triple", 3);

        private static final AlcoveClusterWidth[] UP_TO_DOUBLE = {AUTO, SINGLE, DOUBLE};
        private final String name;
        private final int width;

        AlcoveClusterWidth(String name, int width) {
            this.name = name;
            this.width = width;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        int storedValue() {
            return width;
        }

        int effectiveMaxWidth(int automaticMaxWidth) {
            return this == AUTO ? automaticMaxWidth : Math.min(width, automaticMaxWidth);
        }

        AlcoveClusterWidth next(boolean reverse, int supportedMaxWidth) {
            AlcoveClusterWidth[] cycle = supportedMaxWidth >= 3 ? values() : UP_TO_DOUBLE;
            int currentIndex = 0;
            for (int index = 0; index < cycle.length; index++) {
                if (cycle[index] == this) {
                    currentIndex = index;
                    break;
                }
            }
            int step = reverse ? -1 : 1;
            return cycle[Math.floorMod(currentIndex + step, cycle.length)];
        }

        String debugLabel() {
            return this == AUTO ? "automatic" : Integer.toString(width);
        }

        static AlcoveClusterWidth fromStoredValue(int value) {
            return switch (value) {
                case 1 -> SINGLE;
                case 2 -> DOUBLE;
                case 3 -> TRIPLE;
                default -> AUTO;
            };
        }
    }
}
