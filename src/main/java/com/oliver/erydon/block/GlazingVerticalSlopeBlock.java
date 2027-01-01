package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

public class GlazingVerticalSlopeBlock extends Block implements SimpleWaterloggedBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final Map<Direction, VoxelShape> CULLING = new EnumMap<>(Direction.class);

    static {
        VoxelShape northShape = createNorthDiagonalFrameShape();
        CULLING.put(Direction.NORTH, northShape);
        CULLING.put(Direction.EAST, rotateShape(Direction.NORTH, Direction.EAST, northShape));
        CULLING.put(Direction.SOUTH, rotateShape(Direction.NORTH, Direction.SOUTH, northShape));
        CULLING.put(Direction.WEST, rotateShape(Direction.NORTH, Direction.WEST, northShape));
    }

    public GlazingVerticalSlopeBlock(BlockBehaviour.Properties settings) {
        super(settings.noOcclusion());
        this.registerDefaultState(this.getStateDefinition().any()
                .setValue(FACING, Direction.NORTH)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction side = ctx.getClickedFace();
        Direction facing;

        if (ctx instanceof com.oliver.erydon.item.GlazingVerticalDiagonalItem.Placement continuation) {
            facing = continuation.facing;
        } else if (side == Direction.UP || side == Direction.DOWN) {
            Vec3 hit = ctx.getClickLocation();
            double fracX = hit.x - Math.floor(hit.x);
            double fracZ = hit.z - Math.floor(hit.z);

            boolean east = fracX >= 0.5D;
            boolean south = fracZ >= 0.5D;

            if (!east && !south) {
                facing = Direction.NORTH;
            } else if (east && !south) {
                facing = Direction.EAST;
            } else if (east && south) {
                facing = Direction.SOUTH;
            } else {
                facing = Direction.WEST;
            }
        } else {
            facing = ctx.getHorizontalDirection().getOpposite();
        }

        return this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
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
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return FramedGlazingShapes.vertical(state.getValue(FACING));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return CULLING.get(state.getValue(FACING));
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction mirroredFacing = switch (mirror) {
            case LEFT_RIGHT -> mirrorLeftRight(state.getValue(FACING));
            case FRONT_BACK -> mirrorFrontBack(state.getValue(FACING));
            case NONE -> state.getValue(FACING);
        };
        return state.setValue(FACING, mirroredFacing);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    private static VoxelShape createNorthDiagonalFrameShape() {
        VoxelShape shape = Shapes.empty();

        for (int z = 0; z < 16; z++) {
            double minZ = z / 16.0;
            double maxZ = (z + 1) / 16.0;
            double minX = (15 - z) / 16.0;
            double maxX = (17 - z) / 16.0;

            shape = Shapes.or(shape, Shapes.box(
                    Math.max(0.0, minX),
                    0.0,
                    minZ,
                    Math.min(1.0, maxX),
                    1.0,
                    maxZ
            ));
        }

        return shape.optimize();
    }

    private static VoxelShape rotateShape(Direction from, Direction to, VoxelShape shape) {
        if (from == to) {
            return shape;
        }

        int turns = (to.get2DDataValue() - from.get2DDataValue() + 4) % 4;
        VoxelShape current = shape;

        for (int i = 0; i < turns; i++) {
            final VoxelShape[] rotated = {Shapes.empty()};
            current.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> rotated[0] = Shapes.or(
                    rotated[0],
                    Shapes.box(1.0 - maxZ, minY, minX, 1.0 - minZ, maxY, maxX)
            ));
            current = rotated[0].optimize();
        }

        return current;
    }

    private static Direction mirrorLeftRight(Direction facing) {
        return switch (facing) {
            case NORTH -> Direction.WEST;
            case EAST -> Direction.SOUTH;
            case SOUTH -> Direction.EAST;
            case WEST -> Direction.NORTH;
            default -> facing;
        };
    }

    private static Direction mirrorFrontBack(Direction facing) {
        return switch (facing) {
            case NORTH -> Direction.EAST;
            case EAST -> Direction.NORTH;
            case SOUTH -> Direction.WEST;
            case WEST -> Direction.SOUTH;
            default -> facing;
        };
    }
}
