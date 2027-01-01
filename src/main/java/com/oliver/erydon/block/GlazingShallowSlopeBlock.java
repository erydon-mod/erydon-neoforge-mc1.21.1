package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;

public class GlazingShallowSlopeBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends GlazingShallowSlopeBlock> codec() {
        return simpleCodec(settings -> new GlazingShallowSlopeBlock(settings, variant));
    }

    public enum Variant {
        LOWER,
        UPPER
    }

    public enum SlopeShape implements StringRepresentable {
        STRAIGHT("straight"),
        INNER_LEFT("inner_left"),
        INNER_RIGHT("inner_right"),
        OUTER_LEFT("outer_left"),
        OUTER_RIGHT("outer_right");

        private final String name;

        SlopeShape(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    // Retained for saved worlds and tools; the registered variant owns the section geometry.
    public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;
    public static final EnumProperty<SlopeShape> SHAPE = EnumProperty.create("shape", SlopeShape.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private final Variant variant;

    Variant variant() {
        return variant;
    }

    public GlazingShallowSlopeBlock(Properties settings, Variant variant) {
        super(settings.noOcclusion());
        this.variant = variant;
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HALF, variant == Variant.UPPER ? Half.TOP : Half.BOTTOM)
                .setValue(SHAPE, SlopeShape.STRAIGHT)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, SHAPE, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // Like shallow stairs, the held lower/upper block chooses the section.
        // Facing follows the player; clicking a ceiling or a high side must not invert it.
        BlockState placed = this.defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection())
                .setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER)
                .setValue(SHAPE, SlopeShape.STRAIGHT);

        return getStateWithShape(placed, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getVoxelForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getVoxelForState(state);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    public boolean canPlaceLiquid(net.minecraft.world.entity.player.Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        return !state.getValue(WATERLOGGED) && fluid == Fluids.WATER;
    }

    @Override
    public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluidState) {
        if (!state.getValue(WATERLOGGED) && fluidState.getType() == Fluids.WATER) {
            world.setBlock(pos, state.setValue(WATERLOGGED, true), Block.UPDATE_ALL);
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
            return true;
        }
        return false;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        if (direction.getAxis().isHorizontal()) {
            return getStateWithShape(state, world, pos);
        }
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        Direction facing = state.getValue(FACING);
        // Reflection reverses corner handedness even when the facing itself is unchanged.
        return state.setValue(FACING, mirror.getRotation(facing).rotate(facing))
                .setValue(SHAPE, swapLeftRight(state.getValue(SHAPE)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    private VoxelShape getVoxelForState(BlockState state) {
        GlazingSlopeGeometry.Profile profile = variant == Variant.UPPER
                ? GlazingSlopeGeometry.Profile.SHALLOW_UPPER
                : GlazingSlopeGeometry.Profile.SHALLOW_LOWER;
        return GlazingSlopeGeometry.shape(profile,
                state.getValue(FACING), state.getValue(SHAPE).getSerializedName(), state.getValue(HALF));
    }

    private BlockState getStateWithShape(BlockState state, BlockGetter world, BlockPos pos) {
        return state.setValue(SHAPE, computeCornerShape(state, world, pos));
    }

    private SlopeShape computeCornerShape(BlockState state, BlockGetter world, BlockPos pos) {
        Direction facing = state.getValue(FACING);

        BlockState front = world.getBlockState(pos.relative(facing));
        if (isSameVariantSlope(front)) {
            Direction frontFacing = front.getValue(FACING);
            if (frontFacing.getAxis() != facing.getAxis()
                    && isDifferentOrientation(state, world, pos, frontFacing.getOpposite())) {
                return frontFacing == facing.getCounterClockWise()
                        ? SlopeShape.INNER_LEFT
                        : SlopeShape.INNER_RIGHT;
            }
        }

        BlockState back = world.getBlockState(pos.relative(facing.getOpposite()));
        if (isSameVariantSlope(back)) {
            Direction backFacing = back.getValue(FACING);
            if (backFacing.getAxis() != facing.getAxis()
                    && isDifferentOrientation(state, world, pos, backFacing)) {
                return backFacing == facing.getCounterClockWise()
                        ? SlopeShape.OUTER_LEFT
                        : SlopeShape.OUTER_RIGHT;
            }
        }

        return SlopeShape.STRAIGHT;
    }

    private boolean isDifferentOrientation(BlockState state, BlockGetter world, BlockPos pos, Direction direction) {
        BlockState other = world.getBlockState(pos.relative(direction));
        return !(isSameVariantSlope(other) && other.getValue(FACING) == state.getValue(FACING));
    }

    private boolean isSameVariantSlope(BlockState otherState) {
        return otherState.getBlock() instanceof GlazingShallowSlopeBlock other && other.variant == this.variant;
    }

    private static SlopeShape swapLeftRight(SlopeShape shape) {
        return switch (shape) {
            case INNER_LEFT -> SlopeShape.INNER_RIGHT;
            case INNER_RIGHT -> SlopeShape.INNER_LEFT;
            case OUTER_LEFT -> SlopeShape.OUTER_RIGHT;
            case OUTER_RIGHT -> SlopeShape.OUTER_LEFT;
            default -> shape;
        };
    }

}
