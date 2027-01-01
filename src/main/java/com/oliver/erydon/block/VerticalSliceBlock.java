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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

@SuppressWarnings("deprecation")
public class VerticalSliceBlock extends Block implements StackableLayer {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape[][] SHAPES = new VoxelShape[4][8];

    static {
        for (int i = 1; i <= 8; i++) {
            int d = i * 2;
            SHAPES[idx(Direction.NORTH)][i - 1] = Block.box(0, 0, 0, d, 16, d);
            SHAPES[idx(Direction.EAST)][i - 1] = Block.box(16 - d, 0, 0, 16, 16, d);
            SHAPES[idx(Direction.SOUTH)][i - 1] = Block.box(16 - d, 0, 16 - d, 16, 16, 16);
            SHAPES[idx(Direction.WEST)][i - 1] = Block.box(0, 0, 16 - d, d, 16, 16);
        }
    }

    public VerticalSliceBlock(Properties settings) {
        super(settings.noOcclusion());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(LAYERS, 1)
                .setValue(WATERLOGGED, false)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, WATERLOGGED, FACING);
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbor, Direction side) {
        return StoneFaceCulling.hidden(state, neighbor, side);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[idx(state.getValue(FACING))][state.getValue(LAYERS) - 1];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[idx(state.getValue(FACING))][state.getValue(LAYERS) - 1];
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return true;
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        if (StackableLayer.placeSeparately(ctx)) return false;
        if (ctx.getItemInHand().is(this.asItem())) {
            return state.getValue(LAYERS) < 8 && ctx.getClickedFace().getAxis() == Direction.Axis.Y;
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
        Direction facing = resolveFacing(pos, ctx.getClickLocation(), ctx.getClickedFace());

        BlockState placed = defaultBlockState()
                .setValue(FACING, facing)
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
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        // Facing labels corners clockwise: NORTH=NW, EAST=NE, SOUTH=SE, WEST=SW.
        // A corner reflection differs from reflecting an axis-aligned face.
        Direction facing = state.getValue(FACING);
        return switch (mirror) {
            case NONE -> state;
            case LEFT_RIGHT -> state.setValue(FACING, switch (facing) {
                case NORTH -> Direction.WEST;
                case EAST -> Direction.SOUTH;
                case SOUTH -> Direction.EAST;
                case WEST -> Direction.NORTH;
                default -> facing;
            });
            case FRONT_BACK -> state.setValue(FACING, switch (facing) {
                case NORTH -> Direction.EAST;
                case EAST -> Direction.NORTH;
                case SOUTH -> Direction.WEST;
                case WEST -> Direction.SOUTH;
                default -> facing;
            });
        };
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        return super.updateShape(state, dir, neighborState, world, pos, neighborPos);
    }

    private static Direction resolveFacing(BlockPos pos, Vec3 hit, Direction side) {
        double fracX = hit.x - pos.getX();
        double fracZ = hit.z - pos.getZ();

        if (side == Direction.UP || side == Direction.DOWN) {
            boolean east = fracX >= 0.5D;
            boolean south = fracZ >= 0.5D;
            if (!east && !south) {
                return Direction.NORTH;
            }
            if (east && !south) {
                return Direction.EAST;
            }
            if (east) {
                return Direction.SOUTH;
            }
            return Direction.WEST;
        }

        Direction attachFace = side.getOpposite();
        return switch (attachFace) {
            case NORTH -> fracX < 0.5D ? Direction.NORTH : Direction.EAST;
            case SOUTH -> fracX < 0.5D ? Direction.WEST : Direction.SOUTH;
            case EAST -> fracZ < 0.5D ? Direction.EAST : Direction.SOUTH;
            case WEST -> fracZ < 0.5D ? Direction.NORTH : Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    private static int idx(Direction direction) {
        return switch (direction) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }
}
