package com.oliver.erydon.block;

import com.oliver.erydon.util.BlockStateTagHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

import java.util.stream.IntStream;

public class LayerBlock extends Block implements StackableLayer {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    // When true, the stack is anchored to the top of the block space (ceiling-oriented)
    public static final BooleanProperty TOP = BooleanProperty.create("top");

    private static final VoxelShape[] BOTTOM_SHAPES = IntStream.rangeClosed(1, 8)
            .mapToObj(i -> Block.box(0, 0, 0, 16, i * 2, 16)) // 2 px per layer from bottom up
            .toArray(VoxelShape[]::new);

    private static final VoxelShape[] TOP_SHAPES = IntStream.rangeClosed(1, 8)
            .mapToObj(i -> Block.box(0, 16 - (i * 2), 0, 16, 16, 16)) // 2 px per layer from top down
            .toArray(VoxelShape[]::new);

    public LayerBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(LAYERS, 1)
                .setValue(WATERLOGGED, false)
                .setValue(TOP, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, WATERLOGGED, TOP);
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbor, Direction side) {
        return StoneFaceCulling.hidden(state, neighbor, side);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        int layers = state.getValue(LAYERS);
        return state.getValue(TOP) ? TOP_SHAPES[layers - 1] : BOTTOM_SHAPES[layers - 1];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        int layers = state.getValue(LAYERS);
        return state.getValue(TOP) ? TOP_SHAPES[layers - 1] : BOTTOM_SHAPES[layers - 1];
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        // Allow floating placement like standard blocks (no support requirement)
        return true;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        // Do not auto-break when support is removed; behave like floating block
        return super.updateShape(state, dir, neighbour, world, pos, neighbourPos);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state;
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        if (StackableLayer.placeSeparately(context)) return false;
        int layers = state.getValue(LAYERS);
        if (layers < 8 && context.getItemInHand().getItem() instanceof BlockItem blockItem && blockItem.getBlock() == this) {
            Direction side = context.getClickedFace();
            // Only allow in-place stacking when clicking top or bottom faces; side faces should place adjacent
            if (side == Direction.UP || side == Direction.DOWN) {
                return true;
            }
            return false;
        }
        return layers == 1 && super.canBeReplaced(state, context);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState existing = ctx.getLevel().getBlockState(ctx.getClickedPos());
        if (existing.is(this)) {
            if (!canBeReplaced(existing, ctx)) return null;
            int layers = existing.getValue(LAYERS);
            // Preserve orientation and waterlogged when adding layers in-place
            return existing
                    .setValue(LAYERS, Math.min(8, layers + 1))
                    .setValue(WATERLOGGED, existing.getValue(WATERLOGGED))
                    .setValue(TOP, existing.getValue(TOP));
        }
        boolean water = ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER;

        Direction side = ctx.getClickedFace();
        boolean top;
        if (side == Direction.UP) {
            // Placing on top face -> bottom-anchored stack
            top = false;
        } else if (side == Direction.DOWN) {
            // Placing on bottom face (underside) -> top-anchored stack
            top = true;
        } else {
            // Placing on a horizontal face: decide by vertical hit position within the target block space
            double localY = ctx.getClickLocation().y - ctx.getClickedPos().getY();
            top = localY > 0.5d;
        }

        return BlockStateTagHelper.applyBlockStateTag(defaultBlockState().setValue(WATERLOGGED, water).setValue(TOP, top), ctx.getItemInHand());
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        ItemStack stack = player.getItemInHand(hand);
        if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() == this) {
            int layers = state.getValue(LAYERS);
            if (layers < 8 && (hit.getDirection() == Direction.UP || hit.getDirection() == Direction.DOWN)) {
                BlockState newState = state.setValue(LAYERS, layers + 1);
                world.setBlock(pos, newState, Block.UPDATE_ALL);
                if (!world.isClientSide) {
                    SoundType soundGroup = newState.getSoundType();
                    world.playSound(null, pos, soundGroup.getPlaceSound(), SoundSource.BLOCKS,
                            (soundGroup.getVolume() + 1.0F) / 2.0F,
                            soundGroup.getPitch() * 0.8F);
                }
                if (!player.getAbilities().instabuild) stack.shrink(1);
                return ItemInteractionResult.SUCCESS;
            }
        }
        return super.useItemOn(usedStack, state, world, pos, player, hand, hit);
    }
}
