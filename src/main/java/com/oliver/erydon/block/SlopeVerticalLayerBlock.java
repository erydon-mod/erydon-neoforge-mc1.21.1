package com.oliver.erydon.block;

import com.oliver.erydon.util.BlockStateTagHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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
import org.jetbrains.annotations.Nullable;

/** Two complementary vertical slope wedges, independently stacked from the bottom of one cell. */
public final class SlopeVerticalLayerBlock extends Block implements StackableLayer {
    private static final int MAX_LAYERS = 8;
    public static final EnumProperty<Diagonal> DIAGONAL = EnumProperty.create("diagonal", Diagonal.class);
    public static final IntegerProperty FIRST_LAYERS = IntegerProperty.create("first_layers", 0, MAX_LAYERS);
    public static final IntegerProperty SECOND_LAYERS = IntegerProperty.create("second_layers", 0, MAX_LAYERS);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final double EPSILON = 1.0e-6;
    private static final double WEDGE_STEP = 1.0 / 16.0;
    private static final VoxelShape[][][] SHAPES = makeShapes();

    public SlopeVerticalLayerBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(DIAGONAL, Diagonal.NORTH_SOUTH)
                .setValue(FIRST_LAYERS, 1).setValue(SECOND_LAYERS, 0).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DIAGONAL, FIRST_LAYERS, SECOND_LAYERS, WATERLOGGED);
    }

    public static int layersAt(BlockState state, Direction corner) {
        Diagonal diagonal = state.getValue(DIAGONAL);
        if (corner == diagonal.first) return state.getValue(FIRST_LAYERS);
        if (corner == diagonal.second()) return state.getValue(SECOND_LAYERS);
        return 0;
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return placementHalf(state, context) != null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        BlockState existing = context.getLevel().getBlockState(pos);
        if (existing.is(this)) {
            IntegerProperty half = placementHalf(existing, context);
            return half == null ? null : dryIfFull(existing.setValue(half, existing.getValue(half) + 1));
        }

        Direction corner = SlopeVerticalBlock.placementCorner(context);
        Diagonal diagonal = Diagonal.forCorner(corner);
        BlockState initial = heights(defaultBlockState(), diagonal, corner, 1, 0)
                .setValue(WATERLOGGED, context.getLevel().getFluidState(pos).getType() == Fluids.WATER);
        BlockState copied = BlockStateTagHelper.applyBlockStateTag(initial, context.getItemInHand());
        return copied.getValue(FIRST_LAYERS) == 0 && copied.getValue(SECOND_LAYERS) == 0 ? initial : dryIfFull(copied);
    }

    private @Nullable IntegerProperty placementHalf(BlockState state, BlockPlaceContext context) {
        if (StackableLayer.placeSeparately(context) || !context.getItemInHand().is(asItem()) || isFull(state)) return null;

        var hit = context.getClickLocation();
        BlockPos pos = context.getClickedPos();
        double x = hit.x - pos.getX(), y = hit.y - pos.getY(), z = hit.z - pos.getZ();
        Diagonal diagonal = state.getValue(DIAGONAL);
        double plane = diagonal.distanceFromSplit(x, z);
        IntegerProperty half = plane <= 0 ? FIRST_LAYERS : SECOND_LAYERS;
        Direction face = context.getClickedFace();

        if (context.replacingClickedOnBlock() && face.getAxis().isHorizontal()) {
            double coordinate = face.getAxis() == Direction.Axis.X ? x : z;
            boolean onStep = coordinate > EPSILON && coordinate < 1 - EPSILON
                    && Math.abs(plane) <= WEDGE_STEP + EPSILON;
            if (onStep) {
                // The inward wall of the taller stack points at the lower half.
                boolean towardsFirst = diagonal.distanceFromSplit(x + face.getStepX(), z + face.getStepZ()) < plane;
                IntegerProperty lower = towardsFirst ? FIRST_LAYERS : SECOND_LAYERS;
                if (state.getValue(lower) < state.getValue(opposite(lower)) && y > height(state, lower) + EPSILON) half = lower;
            } else {
                return null;
            }
        } else if (context.replacingClickedOnBlock() && face == Direction.UP && Math.abs(plane) <= WEDGE_STEP + EPSILON) {
            // The conservative vanilla collision steps overlap the exact diagonal by one pixel.
            IntegerProperty other = opposite(half);
            if (state.getValue(other) > 0 && Math.abs(y - height(state, other)) <= EPSILON
                    && Math.abs(y - height(state, half)) > EPSILON) half = other;
        }
        return state.getValue(half) < MAX_LAYERS ? half : null;
    }

    private static IntegerProperty opposite(IntegerProperty half) {
        return half == FIRST_LAYERS ? SECOND_LAYERS : FIRST_LAYERS;
    }

    private static double height(BlockState state, IntegerProperty half) {
        return state.getValue(half) / (double) MAX_LAYERS;
    }

    private static boolean isFull(BlockState state) {
        return state.getValue(FIRST_LAYERS) == MAX_LAYERS && state.getValue(SECOND_LAYERS) == MAX_LAYERS;
    }

    private static BlockState dryIfFull(BlockState state) {
        return isFull(state) ? state.setValue(WATERLOGGED, false) : state;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(DIAGONAL).ordinal()][state.getValue(FIRST_LAYERS)][state.getValue(SECOND_LAYERS)];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return !isFull(state);
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
        // The slope's non-opaque settings are required for partial shapes. The completed stone cube blocks light.
        return isFull(state) ? world.getMaxLightLevel() : super.getLightBlock(state, world, pos);
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return !isFull(state) && super.propagatesSkylightDown(state, world, pos);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation.rotate(state.getValue(DIAGONAL).first));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction first = state.getValue(DIAGONAL).first;
        Direction mirrored = switch (mirror) {
            case NONE -> first;
            case LEFT_RIGHT -> first == Direction.NORTH ? Direction.WEST : Direction.SOUTH;
            case FRONT_BACK -> first == Direction.NORTH ? Direction.EAST : Direction.NORTH;
        };
        return transform(state, mirrored);
    }

    private static BlockState transform(BlockState state, Direction first) {
        return heights(state, Diagonal.forCorner(first), first, state.getValue(FIRST_LAYERS), state.getValue(SECOND_LAYERS));
    }

    private static BlockState heights(BlockState state, Diagonal diagonal, Direction corner, int selected, int opposite) {
        boolean first = corner == diagonal.first;
        return state.setValue(DIAGONAL, diagonal).setValue(FIRST_LAYERS, first ? selected : opposite)
                .setValue(SECOND_LAYERS, first ? opposite : selected);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) && !isFull(state) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public boolean canPlaceLiquid(net.minecraft.world.entity.player.Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        return !isFull(state) && StackableLayer.super.canPlaceLiquid(player, world, pos, state, fluid);
    }

    @Override
    public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluid) {
        return !isFull(state) && StackableLayer.super.placeLiquid(world, pos, state, fluid);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (!getFluidState(state).isEmpty()) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    private static VoxelShape[][][] makeShapes() {
        VoxelShape[] slabs = new VoxelShape[MAX_LAYERS + 1];
        VoxelShape[][] wedges = new VoxelShape[MAX_LAYERS + 1][];
        slabs[0] = Shapes.empty();
        for (int count = 1; count <= MAX_LAYERS; count++) {
            slabs[count] = count == MAX_LAYERS ? Shapes.block() : box(0, 0, 0, 16, 2 * count, 16);
            wedges[count] = SlopeVerticalBlock.wedgesAtHeight(2 * count);
        }
        VoxelShape[][][] shapes = new VoxelShape[Diagonal.values().length][MAX_LAYERS + 1][MAX_LAYERS + 1];
        for (Diagonal diagonal : Diagonal.values()) {
            for (int a = 0; a <= MAX_LAYERS; a++) for (int b = 0; b <= MAX_LAYERS; b++) {
                int shorter = Math.min(a, b), taller = Math.max(a, b);
                Direction corner = a > b ? diagonal.first : diagonal.second();
                shapes[diagonal.ordinal()][a][b] = a == b ? slabs[a]
                        : Shapes.or(slabs[shorter], wedges[taller][corner.get2DDataValue()]);
            }
        }
        return shapes;
    }

    public enum Diagonal implements StringRepresentable {
        NORTH_SOUTH("north_south", Direction.NORTH),
        EAST_WEST("east_west", Direction.EAST);

        private final String id;
        private final Direction first;

        Diagonal(String id, Direction first) {
            this.id = id;
            this.first = first;
        }

        public Direction first() { return first; }
        public Direction second() { return first.getOpposite(); }

        static Diagonal forCorner(Direction corner) {
            return corner.getAxis() == Direction.Axis.Z ? NORTH_SOUTH : EAST_WEST;
        }

        double distanceFromSplit(double x, double z) {
            return this == NORTH_SOUTH ? x + z - 1 : z - x;
        }

        @Override
        public String getSerializedName() { return id; }
    }
}
