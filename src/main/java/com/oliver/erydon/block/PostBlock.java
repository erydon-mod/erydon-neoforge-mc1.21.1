package com.oliver.erydon.block;

import com.oliver.erydon.util.BlockStateTagHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

@SuppressWarnings("deprecation")
public class PostBlock extends Block implements StackableLayer {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final EnumProperty<AxisMode> AXIS = EnumProperty.create("axis", AxisMode.class);

    private static final VoxelShape[][] SHAPES = new VoxelShape[AxisMode.values().length][8];

    static {
        for (int i = 1; i <= 8; i++) {
            int d = i * 2;
            int min = (16 - d) / 2;
            int max = min + d;

            SHAPES[AxisMode.VERTICAL.ordinal()][i - 1] = Block.box(min, 0, min, max, 16, max);
            SHAPES[AxisMode.HORIZONTAL_X.ordinal()][i - 1] = Block.box(0, min, min, 16, max, max);
            SHAPES[AxisMode.HORIZONTAL_Z.ordinal()][i - 1] = Block.box(min, min, 0, max, max, 16);
        }
    }

    public PostBlock(Properties settings) {
        super(settings.noOcclusion());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(LAYERS, 1)
                .setValue(WATERLOGGED, false)
                .setValue(AXIS, AxisMode.VERTICAL));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, WATERLOGGED, AXIS);
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbor, Direction side) {
        return StoneFaceCulling.hidden(state, neighbor, side);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(AXIS).ordinal()][state.getValue(LAYERS) - 1];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(AXIS).ordinal()][state.getValue(LAYERS) - 1];
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return true;
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        if (StackableLayer.placeSeparately(ctx)) return false;
        if (ctx.getItemInHand().is(this.asItem()) && state.getValue(LAYERS) < 8) {
            return true;
        }
        return state.getValue(LAYERS) == 1 && super.canBeReplaced(state, ctx);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockState existing = ctx.getLevel().getBlockState(pos);
        if (existing.is(this)) {
            if (!canBeReplaced(existing, ctx)) return null;
            return existing.setValue(LAYERS, existing.getValue(LAYERS) + 1);
        }

        boolean waterlogged = ctx.getLevel().getFluidState(pos).getType() == Fluids.WATER;
        BlockState placed = defaultBlockState()
                .setValue(AXIS, AxisMode.fromSide(ctx.getClickedFace()))
                .setValue(WATERLOGGED, waterlogged);
        return BlockStateTagHelper.applyBlockStateTag(placed, ctx.getItemInHand());
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(this.asItem()) || state.getValue(LAYERS) >= 8) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (player.isShiftKeyDown() || hit.getDirection().getAxis() != Direction.Axis.Y) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        BlockState newState = state.setValue(LAYERS, state.getValue(LAYERS) + 1);
        world.setBlock(pos, newState, Block.UPDATE_ALL);
        if (!world.isClientSide) {
            SoundType soundGroup = newState.getSoundType();
            world.playSound(player, pos, soundGroup.getPlaceSound(), SoundSource.BLOCKS,
                    (soundGroup.getVolume() + 1.0F) / 2.0F,
                    soundGroup.getPitch() * 0.8F);
        }
        if (!player.isCreative()) {
            held.shrink(1);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        AxisMode axis = state.getValue(AXIS);
        if (axis == AxisMode.VERTICAL) {
            return state;
        }
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            return state.setValue(AXIS, axis == AxisMode.HORIZONTAL_X ? AxisMode.HORIZONTAL_Z : AxisMode.HORIZONTAL_X);
        }
        return state;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        return super.updateShape(state, dir, neighborState, world, pos, neighborPos);
    }

    public enum AxisMode implements StringRepresentable {
        VERTICAL("y"),
        HORIZONTAL_X("x"),
        HORIZONTAL_Z("z");

        private final String name;

        AxisMode(String name) {
            this.name = name;
        }

        static AxisMode fromSide(Direction side) {
            return switch (side.getAxis()) {
                case X -> HORIZONTAL_X;
                case Z -> HORIZONTAL_Z;
                case Y -> VERTICAL;
            };
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }
}
