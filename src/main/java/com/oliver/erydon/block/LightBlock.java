package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.ErydonConfig;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceArray;

public class LightBlock extends Block implements ClusterRebuildableBlock, ConfigurableLuminance {

    /**
     * Direction towards the supporting block (same convention as CoverBlock / LayerVertical...)
     * Property name is still "facing".
     */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public static final EnumProperty<Frame> FRAME = EnumProperty.create("frame", Frame.class);
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final EnumProperty<Bracket> BRACKET = EnumProperty.create("bracket", Bracket.class);
    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private static final boolean SHARE_MODERN_SHAPES = Boolean.parseBoolean(System.getProperty("erydon.perf.share_light_layer_shapes", "true"));
    private static final ThreadLocal<Boolean> REFLOWING = ThreadLocal.withInitial(() -> false);
    private final Layout layout;

    // Base orientation is FACING=NORTH (supported by north wall).
    private static final VoxelShape SMALL_BODY_SHAPE_NORTH = makeSmallBodyShape();
    private static final VoxelShape SMALL_BODY_SHAPE_EAST = rotateYByQuarter(SMALL_BODY_SHAPE_NORTH, 1);
    private static final VoxelShape SMALL_BODY_SHAPE_SOUTH = rotateYByQuarter(SMALL_BODY_SHAPE_NORTH, 2);
    private static final VoxelShape SMALL_BODY_SHAPE_WEST = rotateYByQuarter(SMALL_BODY_SHAPE_NORTH, 3);

    private static final VoxelShape LARGE_END_TOP_SHAPE_NORTH = makeLargeEndShape();
    private static final VoxelShape LARGE_END_TOP_SHAPE_EAST = rotateYByQuarter(LARGE_END_TOP_SHAPE_NORTH, 1);
    private static final VoxelShape LARGE_END_TOP_SHAPE_SOUTH = rotateYByQuarter(LARGE_END_TOP_SHAPE_NORTH, 2);
    private static final VoxelShape LARGE_END_TOP_SHAPE_WEST = rotateYByQuarter(LARGE_END_TOP_SHAPE_NORTH, 3);

    private static final VoxelShape LARGE_END_BOTTOM_SHAPE_NORTH = rotateYByQuarter(rotateX180(LARGE_END_TOP_SHAPE_NORTH), 2);
    private static final VoxelShape LARGE_END_BOTTOM_SHAPE_EAST = rotateYByQuarter(LARGE_END_BOTTOM_SHAPE_NORTH, 1);
    private static final VoxelShape LARGE_END_BOTTOM_SHAPE_SOUTH = rotateYByQuarter(LARGE_END_BOTTOM_SHAPE_NORTH, 2);
    private static final VoxelShape LARGE_END_BOTTOM_SHAPE_WEST = rotateYByQuarter(LARGE_END_BOTTOM_SHAPE_NORTH, 3);

    private static final VoxelShape LARGE_MID_SHAPE_NORTH = makeLargeMidShape();
    private static final VoxelShape LARGE_MID_SHAPE_EAST = rotateYByQuarter(LARGE_MID_SHAPE_NORTH, 1);
    private static final VoxelShape LARGE_MID_SHAPE_SOUTH = rotateYByQuarter(LARGE_MID_SHAPE_NORTH, 2);
    private static final VoxelShape LARGE_MID_SHAPE_WEST = rotateYByQuarter(LARGE_MID_SHAPE_NORTH, 3);

    private static final VoxelShape BRACKET_FULL_SHAPE_NORTH = makeBracketFullShape();
    private static final VoxelShape BRACKET_FULL_SHAPE_EAST = rotateYByQuarter(BRACKET_FULL_SHAPE_NORTH, 1);
    private static final VoxelShape BRACKET_FULL_SHAPE_SOUTH = rotateYByQuarter(BRACKET_FULL_SHAPE_NORTH, 2);
    private static final VoxelShape BRACKET_FULL_SHAPE_WEST = rotateYByQuarter(BRACKET_FULL_SHAPE_NORTH, 3);

    private static final VoxelShape BRACKET_HALF_BOTTOM_SHAPE_NORTH = makeBracketHalfShape();
    private static final VoxelShape BRACKET_HALF_BOTTOM_SHAPE_EAST = rotateYByQuarter(BRACKET_HALF_BOTTOM_SHAPE_NORTH, 1);
    private static final VoxelShape BRACKET_HALF_BOTTOM_SHAPE_SOUTH = rotateYByQuarter(BRACKET_HALF_BOTTOM_SHAPE_NORTH, 2);
    private static final VoxelShape BRACKET_HALF_BOTTOM_SHAPE_WEST = rotateYByQuarter(BRACKET_HALF_BOTTOM_SHAPE_NORTH, 3);

    private static final VoxelShape BRACKET_HALF_TOP_SHAPE_NORTH = rotateYByQuarter(rotateX180(BRACKET_HALF_BOTTOM_SHAPE_NORTH), 2);
    private static final VoxelShape BRACKET_HALF_TOP_SHAPE_EAST = rotateYByQuarter(BRACKET_HALF_TOP_SHAPE_NORTH, 1);
    private static final VoxelShape BRACKET_HALF_TOP_SHAPE_SOUTH = rotateYByQuarter(BRACKET_HALF_TOP_SHAPE_NORTH, 2);
    private static final VoxelShape BRACKET_HALF_TOP_SHAPE_WEST = rotateYByQuarter(BRACKET_HALF_TOP_SHAPE_NORTH, 3);

    private static final VoxelShape WALL_BASE_SHAPE_NORTH = makeWallBaseShape();
    private static final VoxelShape WALL_BASE_SHAPE_EAST = rotateYByQuarter(WALL_BASE_SHAPE_NORTH, 1);
    private static final VoxelShape WALL_BASE_SHAPE_SOUTH = rotateYByQuarter(WALL_BASE_SHAPE_NORTH, 2);
    private static final VoxelShape WALL_BASE_SHAPE_WEST = rotateYByQuarter(WALL_BASE_SHAPE_NORTH, 3);

    private static final VoxelShape WALL_SINGLE_SHAPE_NORTH = Shapes.or(
            WALL_BASE_SHAPE_NORTH,
            Shapes.box(5.25 / 16.0, 10.5 / 16.0, 0.25 / 16.0, 10.75 / 16.0, 1.0, 5.75 / 16.0)
    );
    private static final VoxelShape WALL_SINGLE_SHAPE_EAST = rotateYByQuarter(WALL_SINGLE_SHAPE_NORTH, 1);
    private static final VoxelShape WALL_SINGLE_SHAPE_SOUTH = rotateYByQuarter(WALL_SINGLE_SHAPE_NORTH, 2);
    private static final VoxelShape WALL_SINGLE_SHAPE_WEST = rotateYByQuarter(WALL_SINGLE_SHAPE_NORTH, 3);

    private static final VoxelShape WALL_DOUBLE_SHAPE_NORTH = Shapes.or(
            WALL_BASE_SHAPE_NORTH,
            Shapes.box(1.75 / 16.0, 10.5 / 16.0, 0.25 / 16.0, 14.25 / 16.0, 1.0, 5.75 / 16.0)
    );
    private static final VoxelShape WALL_DOUBLE_SHAPE_EAST = rotateYByQuarter(WALL_DOUBLE_SHAPE_NORTH, 1);
    private static final VoxelShape WALL_DOUBLE_SHAPE_SOUTH = rotateYByQuarter(WALL_DOUBLE_SHAPE_NORTH, 2);
    private static final VoxelShape WALL_DOUBLE_SHAPE_WEST = rotateYByQuarter(WALL_DOUBLE_SHAPE_NORTH, 3);

    public static int luminance(BlockState state) {
        if (!state.getValue(LIT)) {
            return 0;
        }
        return state.getBlock() instanceof WallLightBlock ? ErydonConfig.wallLightLevel() : ErydonConfig.modernLightLevel();
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    private static VoxelShape rotateYByQuarter(VoxelShape shape, int quarterTurnsClockwise) {
        int turns = Math.floorMod(quarterTurnsClockwise, 4);
        VoxelShape current = shape;
        for (int i = 0; i < turns; i++) {
            current = rotateY90(current);
        }
        return current;
    }

    private static VoxelShape rotateY90(VoxelShape shape) {
        // Rotate 90 deg around Y: NORTH -> EAST -> SOUTH -> WEST
        final VoxelShape[] out = new VoxelShape[]{Shapes.empty()};
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            double newMinX = 1.0 - maxZ;
            double newMaxX = 1.0 - minZ;
            double newMinZ = minX;
            double newMaxZ = maxX;
            out[0] = Shapes.joinUnoptimized(out[0],
                    Shapes.box(newMinX, minY, newMinZ, newMaxX, maxY, newMaxZ),
                    BooleanOp.OR);
        });
        return out[0];
    }

    private static VoxelShape rotateX180(VoxelShape shape) {
        final VoxelShape[] out = new VoxelShape[]{Shapes.empty()};
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            double newMinY = 1.0 - maxY;
            double newMaxY = 1.0 - minY;
            double newMinZ = 1.0 - maxZ;
            double newMaxZ = 1.0 - minZ;
            out[0] = Shapes.joinUnoptimized(out[0],
                    Shapes.box(minX, newMinY, newMinZ, maxX, newMaxY, newMaxZ),
                    BooleanOp.OR);
        });
        return out[0];
    }

    private static VoxelShape makeSmallBodyShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.7110848040456362, 0.375, 0.018140683436089156, 0.7423348040456362, 0.625, 0.08064068343608916), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.6439413540764009, 0.1875, 0.11554322907640086, 0.7064413540764009, 0.8125, 0.14679322907640086), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.562651278091751, 0.0625, 0.16581165476026347, 0.625151278091751, 0.9375, 0.19706165476026347), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.46886875, 0, 0.179818125, 0.53136875, 1, 0.211068125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.37484872190824897, 0.0625, 0.16581165476026347, 0.43734872190824897, 0.9375, 0.19706165476026347), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.29355864592359915, 0.1875, 0.11554322907640086, 0.35605864592359915, 0.8125, 0.14679322907640086), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.25766519595436377, 0.375, 0.018140683436089156, 0.28891519595436377, 0.625, 0.08064068343608916), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeBracketFullShape() {
        return Shapes.box(0.377625, 0.37745875, 0, 0.621375, 0.62254125, 0.03125);
    }

    private static VoxelShape makeLargeEndShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.711084886027292, 0, 0.0340756802170752, 0.742334886027292, 0.25, 0.0965756802170752), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.6439414502815644, 0, 0.1314778321546768, 0.7064414502815644, 0.625, 0.1627278321546768), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.5626520704792513, 0, 0.18174670108213728, 0.6251520704792513, 0.875, 0.21299670108213728), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.46886875, 0, 0.195753125, 0.53136875, 1, 0.227003125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.37484792952074875, 0, 0.18174670108213728, 0.43734792952074875, 0.875, 0.21299670108213728), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.2935585497184357, 0, 0.1314778321546768, 0.3560585497184357, 0.625, 0.1627278321546768), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.257665113972708, 0, 0.03407568021707519, 0.288915113972708, 0.25, 0.09657568021707519), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeLargeMidShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.7110847797602634, 0, 0.034075653091751035, 0.7423347797602634, 1, 0.09657565309175103), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.6595667960181391, 0, 0.11585278713466263, 0.6908167960181391, 1, 0.17835278713466263), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.5626521422688963, 0, 0.18174660718497126, 0.6251521422688963, 1, 0.21299660718497126), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.46886875, 0, 0.195753125, 0.53136875, 1, 0.227003125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.37484790530639595, 0, 0.18174636800782604, 0.43734790530639595, 1, 0.21299636800782604), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.30918338704012266, 0, 0.11585322907640089, 0.34043338704012266, 1, 0.1783532290764009), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.25766526781502874, 0, 0.03407589226889626, 0.28891526781502874, 1, 0.09657589226889626), BooleanOp.OR);
        return shape;
    }

    private static VoxelShape makeBracketHalfShape() {
        return Shapes.box(0.37745875, 0, 0, 0.62254125, 0.14850000000000002, 0.03125);
    }

    private static VoxelShape makeWallBaseShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(6.75 / 16.0, 8.75 / 16.0, 0, 9.25 / 16.0, 11.25 / 16.0, 0.5 / 16.0), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(7.25 / 16.0, 9.5 / 16.0, 0, 8.75 / 16.0, 10.5 / 16.0, 3.0 / 16.0), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(7.25 / 16.0, 0.5 / 16.0, 2.75 / 16.0, 8.75 / 16.0, 11.0 / 16.0, 3.25 / 16.0), BooleanOp.OR);
        return shape;
    }

    public LightBlock(Properties settings) {
        this(settings, Layout.MODERN);
    }

    public LightBlock(Properties settings, Layout layout) {
        super(settings.dynamicShape());
        this.layout = layout;
        BlockState defaultState = this.getStateDefinition().any()
                .setValue(FACING, Direction.NORTH)
                .setValue(FRAME, Frame.BRONZE)
                .setValue(STYLE, Style.SINGLE)
                .setValue(LIT, true);
        if (!usesCompactWallStateSchema()) {
            defaultState = defaultState
                    .setValue(PART, Part.SINGLE)
                    .setValue(BRACKET, layout == Layout.MODERN ? Bracket.FULL : Bracket.NONE);
        }
        this.registerDefaultState(defaultState);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (layout == Layout.WALL) {
            return getWallPlacementState(ctx);
        }

        Direction side = ctx.getClickedFace();
        BlockPos pos = ctx.getClickedPos();
        Level world = ctx.getLevel();

        Direction facing;
        Frame frame = Frame.BRONZE;
        boolean lit = true;

        if (side.getAxis().isHorizontal()) {
            // Wall placement: facing points at the support block.
            facing = side.getOpposite();

            BlockState source = findVerticalStyleSource(world, pos, facing);
            if (source != null) {
                frame = source.getValue(FRAME);
                lit = source.getValue(LIT);
            }
        } else {
            // Top/bottom click convenience: inherit support direction from a neighbour.
            BlockState source = findAnyVerticalSource(world, pos);
            if (source == null) {
                return null;
            }
            facing = source.getValue(FACING);
            frame = source.getValue(FRAME);
            lit = source.getValue(LIT);
        }

        BlockState placed = this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(FRAME, frame)
                .setValue(PART, Part.SINGLE)
                .setValue(BRACKET, Bracket.FULL)
                .setValue(LIT, lit);

        return placed.canSurvive(world, pos) ? placed : null;
    }

    private @Nullable BlockState getWallPlacementState(BlockPlaceContext ctx) {
        Direction side = ctx.getClickedFace();
        BlockPos pos = ctx.getClickedPos();
        Level world = ctx.getLevel();

        Direction facing;
        Frame frame = Frame.BRONZE;
        Style style = Style.SINGLE;
        boolean lit = true;

        if (side.getAxis().isHorizontal()) {
            facing = side.getOpposite();

            BlockState source = findVerticalStyleSource(world, pos, facing);
            if (source != null) {
                frame = source.getValue(FRAME);
                style = source.getValue(STYLE);
                lit = source.getValue(LIT);
            }
        } else {
            BlockState source = findAnyVerticalSource(world, pos);
            if (source == null) {
                return null;
            }
            facing = source.getValue(FACING);
            frame = source.getValue(FRAME);
            style = source.getValue(STYLE);
            lit = source.getValue(LIT);
        }

        BlockState placed = this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(FRAME, frame)
                .setValue(STYLE, style)
                .setValue(LIT, lit);
        if (!usesCompactWallStateSchema()) {
            placed = placed
                    .setValue(PART, Part.SINGLE)
                    .setValue(BRACKET, Bracket.NONE);
        }

        return placed.canSurvive(world, pos) ? placed : null;
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (layout != Layout.MODERN || world.isClientSide || REFLOWING.get()) {
            return;
        }
        reflowCluster(world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (layout != Layout.MODERN) {
            super.onRemove(state, world, pos, newState, moved);
            return;
        }

        if (!world.isClientSide && !REFLOWING.get()) {
            boolean changedClusterKey = state.is(this)
                    && (!newState.is(this) || !hasSameClusterKey(state, newState));
            boolean changedAutoState = newState.is(this)
                    && (!state.is(this)
                    || state.getValue(PART) != newState.getValue(PART)
                    || state.getValue(BRACKET) != newState.getValue(BRACKET)
                    || !hasSameClusterKey(state, newState));

            if (changedClusterKey) {
                reflowCluster(world, pos.above());
                reflowCluster(world, pos.below());
            }
            if (changedAutoState) {
                reflowCluster(world, pos);
            }
        }

        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return getShape(state, world, pos, CollisionContext.empty());
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        Direction supportDir = state.getValue(FACING);
        BlockPos supportPos = pos.relative(supportDir);
        BlockState support = world.getBlockState(supportPos);
        return StackableLayer.singleVerticalFace(support) != null
                || support.isFaceSturdy(world, supportPos, supportDir.getOpposite());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        Direction supportDir = state.getValue(FACING);
        if (direction == supportDir && !state.canSurvive(world, pos)) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }

        return state;
    }

    @Override
    public void neighborChanged(BlockState state, Level world, BlockPos pos, Block sourceBlock,
                               BlockPos sourcePos, boolean notify) {
        if (layout != Layout.MODERN || world.isClientSide || !sourcePos.equals(pos.relative(state.getValue(FACING)))
                || !(WallLightSupport.isLayer(sourceBlock) || WallLightSupport.isLayer(world.getBlockState(sourcePos).getBlock()))) return;
        // The support can move the middle of a run onto or off the mounting plane of either neighbour.
        reflowCluster(world, pos.above());
        reflowCluster(world, pos);
        reflowCluster(world, pos.below());
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && OptionPolicy.apply(server, pos, state, state.cycle(LIT))
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        if (usesCompactWallStateSchema()) {
            builder.add(FACING, FRAME, STYLE, LIT);
            return;
        }
        builder.add(FACING, FRAME, PART, BRACKET, STYLE, LIT);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        WallLightMount mount = WallLightSupport.offset(world, pos, state);
        if (mount == WallLightMount.NONE) return ordinaryShape(state);

        boolean wall = layout == Layout.WALL;
        int variant = wall ? state.getValue(STYLE).ordinal()
                : state.getValue(PART).ordinal() * MountedShapes.BRACKET_COUNT + state.getValue(BRACKET).ordinal();
        var cache = wall ? MountedShapes.WALL : MountedShapes.MODERN;
        int index = variant * WallLightMount.POSE_COUNT + mount.cacheIndex();
        VoxelShape cached = cache.get(index);
        if (cached != null) return cached;
        VoxelShape shape = ordinaryShape(state).move(mount.x(), 0, mount.z());
        return cache.compareAndSet(index, null, shape) ? shape : cache.get(index);
    }

    private VoxelShape ordinaryShape(BlockState state) {
        if (layout == Layout.WALL) {
            Direction facing = state.getValue(FACING);
            return switch (state.getValue(STYLE)) {
                case SINGLE -> shapeForFacing(facing, WALL_SINGLE_SHAPE_NORTH, WALL_SINGLE_SHAPE_EAST, WALL_SINGLE_SHAPE_SOUTH, WALL_SINGLE_SHAPE_WEST);
                case DOUBLE -> shapeForFacing(facing, WALL_DOUBLE_SHAPE_NORTH, WALL_DOUBLE_SHAPE_EAST, WALL_DOUBLE_SHAPE_SOUTH, WALL_DOUBLE_SHAPE_WEST);
            };
        }

        Direction facing = state.getValue(FACING);
        Part part = state.getValue(PART);
        Bracket bracket = state.getValue(BRACKET);
        return SHARE_MODERN_SHAPES ? ModernShapes.SHAPES[facing.get2DDataValue()][part.ordinal()][bracket.ordinal()]
                : makeModernShape(facing, part, bracket);
    }

    private static final class MountedShapes {
        private static final int BRACKET_COUNT = Bracket.values().length;
        private static final AtomicReferenceArray<VoxelShape> WALL =
                new AtomicReferenceArray<>(Style.values().length * WallLightMount.POSE_COUNT);
        private static final AtomicReferenceArray<VoxelShape> MODERN =
                new AtomicReferenceArray<>(Part.values().length * BRACKET_COUNT * WallLightMount.POSE_COUNT);
    }

    private static final class ModernShapes {
        private static final VoxelShape[][][] SHAPES = makeShapes();

        private static VoxelShape[][][] makeShapes() {
            Part[] parts = Part.values();
            Bracket[] brackets = Bracket.values();
            VoxelShape[][][] shapes = new VoxelShape[4][parts.length][brackets.length];
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (Part part : parts) {
                    for (Bracket bracket : brackets) {
                        shapes[facing.get2DDataValue()][part.ordinal()][bracket.ordinal()] =
                                makeModernShape(facing, part, bracket);
                    }
                }
            }
            return shapes;
        }
    }

    private static VoxelShape makeModernShape(Direction facing, Part part, Bracket bracketType) {
        VoxelShape body = switch (part) {
            case SINGLE -> shapeForFacing(facing, SMALL_BODY_SHAPE_NORTH, SMALL_BODY_SHAPE_EAST, SMALL_BODY_SHAPE_SOUTH, SMALL_BODY_SHAPE_WEST);
            case TOP -> shapeForFacing(facing, LARGE_END_TOP_SHAPE_NORTH, LARGE_END_TOP_SHAPE_EAST, LARGE_END_TOP_SHAPE_SOUTH, LARGE_END_TOP_SHAPE_WEST);
            case MIDDLE -> shapeForFacing(facing, LARGE_MID_SHAPE_NORTH, LARGE_MID_SHAPE_EAST, LARGE_MID_SHAPE_SOUTH, LARGE_MID_SHAPE_WEST);
            case BOTTOM -> shapeForFacing(facing, LARGE_END_BOTTOM_SHAPE_NORTH, LARGE_END_BOTTOM_SHAPE_EAST, LARGE_END_BOTTOM_SHAPE_SOUTH, LARGE_END_BOTTOM_SHAPE_WEST);
        };
        VoxelShape bracket = switch (bracketType) {
            case NONE -> Shapes.empty();
            case FULL -> shapeForFacing(facing, BRACKET_FULL_SHAPE_NORTH, BRACKET_FULL_SHAPE_EAST, BRACKET_FULL_SHAPE_SOUTH, BRACKET_FULL_SHAPE_WEST);
            case HALF_TOP -> shapeForFacing(facing, BRACKET_HALF_TOP_SHAPE_NORTH, BRACKET_HALF_TOP_SHAPE_EAST, BRACKET_HALF_TOP_SHAPE_SOUTH, BRACKET_HALF_TOP_SHAPE_WEST);
            case HALF_BOTTOM -> shapeForFacing(facing, BRACKET_HALF_BOTTOM_SHAPE_NORTH, BRACKET_HALF_BOTTOM_SHAPE_EAST, BRACKET_HALF_BOTTOM_SHAPE_SOUTH, BRACKET_HALF_BOTTOM_SHAPE_WEST);
        };
        return Shapes.or(body, bracket);
    }

    private static VoxelShape shapeForFacing(Direction facing, VoxelShape north, VoxelShape east, VoxelShape south, VoxelShape west) {
        return switch (facing) {
            case NORTH -> north;
            case EAST -> east;
            case SOUTH -> south;
            case WEST -> west;
            default -> north;
        };
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
        // Lighting workers do not need the shape of a non-opaque fixture.
        return 0;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return true;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    private boolean isClusterCompatible(BlockGetter world, BlockState anchor, WallLightMount mount,
                                        BlockPos pos, BlockState candidate) {
        if (!hasSameClusterKey(anchor, candidate)) return false;
        if (layout == Layout.WALL) return true;
        WallLightMount other = WallLightSupport.offset(world, pos, candidate);
        return mount.x() == other.x() && mount.z() == other.z();
    }

    private boolean hasSameClusterKey(BlockState a, BlockState b) {
        return a.is(this)
                && b.is(this)
                && a.getValue(FACING) == b.getValue(FACING)
                && a.getValue(FRAME) == b.getValue(FRAME);
    }

    @Nullable
    private BlockState findVerticalStyleSource(LevelAccessor world, BlockPos pos, Direction facing) {
        BlockState below = world.getBlockState(pos.below());
        if (below.is(this) && below.getValue(FACING) == facing) {
            return below;
        }

        BlockState above = world.getBlockState(pos.above());
        if (above.is(this) && above.getValue(FACING) == facing) {
            return above;
        }

        return null;
    }

    @Nullable
    private BlockState findAnyVerticalSource(LevelAccessor world, BlockPos pos) {
        BlockState below = world.getBlockState(pos.below());
        if (below.is(this)) {
            return below;
        }

        BlockState above = world.getBlockState(pos.above());
        if (above.is(this)) {
            return above;
        }

        return null;
    }

    public boolean applyOptions(ServerPlayer player, BlockPos seed, BlockState before, BlockState desired) {
        var world = player.serverLevel();
        if (REFLOWING.get() || ClusterRecalcSafety.unsafeResult(Set.of(seed)) != null) return false;
        boolean modern = layout == Layout.MODERN;
        var mount = modern ? WallLightSupport.offset(world, seed, before) : WallLightMount.NONE;
        var bottom = findClusterEnd(world, seed, before, mount, Direction.DOWN);
        var top = findClusterEnd(world, seed, before, mount, Direction.UP);
        boolean frame = before.getValue(FRAME) != desired.getValue(FRAME);
        // A new frame may join another compatible strip at either end.
        var first = modern && frame ? findClusterEnd(world, bottom, desired, mount, Direction.DOWN) : bottom;
        var last = modern && frame ? findClusterEnd(world, top, desired, mount, Direction.UP) : top;
        for (var cell : BlockPos.betweenClosed(first, last)) if (!OptionPolicy.editable(player, cell)) return false;

        REFLOWING.set(true);
        try {
            for (var cell : BlockPos.betweenClosed(bottom, top)) {
                var current = world.getBlockState(cell);
                var next = current;
                if (frame) next = next.setValue(FRAME, desired.getValue(FRAME));
                if (before.getValue(LIT) != desired.getValue(LIT)) next = next.setValue(LIT, desired.getValue(LIT));
                if (!modern && cell.equals(seed)) next = next.setValue(STYLE, desired.getValue(STYLE));
                if (current != next) world.setBlock(cell.immutable(), next, Block.UPDATE_ALL);
            }
        } finally {
            REFLOWING.set(false);
        }
        if (modern && frame) reflowCluster(world, seed);
        return true;
    }

    private void reflowCluster(Level world, BlockPos seed) {
        if (REFLOWING.get()) {
            return;
        }

        BlockState anchor = world.getBlockState(seed);
        if (!anchor.is(this)) {
            return;
        }

        WallLightMount mount = WallLightSupport.offset(world, seed, anchor);
        BlockPos bottom = findClusterEnd(world, seed, anchor, mount, Direction.DOWN);
        BlockPos top = findClusterEnd(world, seed, anchor, mount, Direction.UP);
        int height = top.getY() - bottom.getY() + 1;

        REFLOWING.set(true);
        try {
            for (int y = bottom.getY(); y <= top.getY(); y++) {
                int indexFromBottom = y - bottom.getY();
                BlockPos currentPos = new BlockPos(seed.getX(), y, seed.getZ());
                BlockState currentState = world.getBlockState(currentPos);
                if (!isClusterCompatible(world, anchor, mount, currentPos, currentState)) {
                    continue;
                }

                Part part = resolvePart(indexFromBottom, height);
                Bracket bracket = resolveBracket(indexFromBottom, height);
                BlockState updated = currentState.setValue(PART, part).setValue(BRACKET, bracket);
                if (updated != currentState) {
                    world.setBlock(currentPos, updated,
                            ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
                }
            }
        } finally {
            REFLOWING.set(false);
        }
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        if (layout != Layout.MODERN) {
            return ClusterRecalcResult.none();
        }

        BlockState anchor = world.getBlockState(seed);
        if (!anchor.is(this)) {
            return ClusterRecalcResult.none();
        }

        WallLightMount mount = WallLightSupport.offset(world, seed, anchor);
        BlockPos bottom = findClusterEnd(world, seed, anchor, mount, Direction.DOWN);
        BlockPos top = findClusterEnd(world, seed, anchor, mount, Direction.UP);
        Set<BlockPos> positions = new LinkedHashSet<>();

        for (int y = bottom.getY(); y <= top.getY(); y++) {
            BlockPos pos = new BlockPos(seed.getX(), y, seed.getZ());
            if (!ClusterRecalcSafety.claim(pos)) {
                break;
            }
            positions.add(pos);
        }

        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(positions);
        if (unsafe != null) {
            return unsafe;
        }

        reflowCluster(world, seed);
        return new ClusterRecalcResult(positions, true);
    }

    private BlockPos findClusterEnd(LevelAccessor world, BlockPos seed, BlockState anchor,
                                    WallLightMount mount, Direction direction) {
        BlockPos current = seed;
        BlockPos next = current.relative(direction);
        while (isClusterCompatible(world, anchor, mount, next, world.getBlockState(next))) {
            current = next;
            next = current.relative(direction);
        }
        return current;
    }

    private static Part resolvePart(int indexFromBottom, int height) {
        if (height <= 1) {
            return Part.SINGLE;
        }
        if (indexFromBottom == 0) {
            return Part.BOTTOM;
        }
        if (indexFromBottom == height - 1) {
            return Part.TOP;
        }
        return Part.MIDDLE;
    }

    private static Bracket resolveBracket(int indexFromBottom, int height) {
        if (height <= 1) {
            return Bracket.FULL;
        }

        if ((height & 1) == 1) {
            return indexFromBottom == (height / 2) ? Bracket.FULL : Bracket.NONE;
        }

        if (indexFromBottom == (height / 2)) {
            return Bracket.HALF_BOTTOM;
        }
        if (indexFromBottom == (height / 2) - 1) {
            return Bracket.HALF_TOP;
        }
        return Bracket.NONE;
    }

    protected boolean usesCompactWallStateSchema() {
        return false;
    }

    public enum Frame implements StringRepresentable {
        BRONZE("bronze"),
        SILVER("silver");

        private final String id;

        Frame(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public enum Part implements StringRepresentable {
        SINGLE("single"),
        TOP("top"),
        MIDDLE("middle"),
        BOTTOM("bottom");

        private final String id;

        Part(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public enum Bracket implements StringRepresentable {
        NONE("none"),
        FULL("full"),
        HALF_TOP("half_top"),
        HALF_BOTTOM("half_bottom");

        private final String id;

        Bracket(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public enum Style implements StringRepresentable {
        SINGLE("single"),
        DOUBLE("double");

        private final String id;

        Style(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public enum Layout {
        MODERN,
        WALL
    }
}
