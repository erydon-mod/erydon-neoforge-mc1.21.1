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
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;


public class SlopeVerticalBlock extends Block implements SimpleWaterloggedBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    public SlopeVerticalBlock(BlockBehaviour.Properties settings) {
        super(settings);
        this.registerDefaultState(this.getStateDefinition().any()
                .setValue(FACING, Direction.NORTH)
                .setValue(WATERLOGGED, false));
    }

    static {
        VoxelShape northShape = createNorthWedgeShape(16);
        SHAPES.put(Direction.NORTH, northShape);
        SHAPES.put(Direction.EAST, rotateShape(Direction.NORTH, Direction.EAST, northShape));
        SHAPES.put(Direction.SOUTH, rotateShape(Direction.NORTH, Direction.SOUTH, northShape));
        SHAPES.put(Direction.WEST, rotateShape(Direction.NORTH, Direction.WEST, northShape));
    }


    static VoxelShape[] wedgesAtHeight(int height) {
        VoxelShape north = createNorthWedgeShape(height);
        VoxelShape[] wedges = new VoxelShape[4];
        for (Direction corner : Direction.Plane.HORIZONTAL) {
            wedges[corner.get2DDataValue()] = rotateShape(Direction.NORTH, corner, north);
        }
        return wedges;
    }

    private static VoxelShape createNorthWedgeShape(int height) {
        VoxelShape shape = Shapes.empty();

        // z: north -> south, x: west -> east
        // Approximate region: x + z <= 16 (right triangle).
        for (int z = 0; z < 16; z++) {
            double zMin = z;
            double zMax = z + 1;
            double xMax = 16 - z; // shrink X as z increases (towards south)

            if (xMax <= 0) continue;

            shape = Shapes.or(
                    shape,
                    Shapes.box(
                            0.0 / 16.0,      // minX
                            0.0 / 16.0,      // minY
                            zMin / 16.0,     // minZ
                            xMax / 16.0,     // maxX
                            height / 16.0,   // maxY
                            zMax / 16.0      // maxZ
                    )
            );
        }

        return shape.optimize();
    }


    private static VoxelShape rotateShape(Direction from, Direction to, VoxelShape shape) {
        if (from == to) return shape;
        if (!from.getAxis().isHorizontal() || !to.getAxis().isHorizontal()) {
            return shape;
        }

        int times = (to.get2DDataValue() - from.get2DDataValue() + 4) % 4;
        VoxelShape result = shape;

        for (int i = 0; i < times; i++) {
            VoxelShape[] buffer = new VoxelShape[]{Shapes.empty()};
            VoxelShape before = result;

            before.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
                // 90° rotation: (x, z) -> (1 - z, x)
                double newMinX = 1.0 - maxZ;
                double newMinZ = minX;
                double newMaxX = 1.0 - minZ;
                double newMaxZ = maxX;

                buffer[0] = Shapes.or(
                        buffer[0],
                        Shapes.box(newMinX, minY, newMinZ, newMaxX, maxY, newMaxZ)
                );
            });

            result = buffer[0].optimize();
        }

        return result;
    }


    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        boolean waterlogged = ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER;
        return this.defaultBlockState()
                .setValue(FACING, placementCorner(ctx))
                .setValue(WATERLOGGED, waterlogged);
    }

    static Direction placementCorner(BlockPlaceContext ctx) {
        Direction side = ctx.getClickedFace();
        // Only do quadrant logic when placing on a horizontal face
        if (side == Direction.UP || side == Direction.DOWN) {
            Vec3 hit = ctx.getClickLocation();

            // Fractional position within the block: 0..1 where
            // x: 0 = west, 1 = east
            // z: 0 = north, 1 = south
            double fracX = hit.x - Math.floor(hit.x);
            double fracZ = hit.z - Math.floor(hit.z);

            boolean east = fracX >= 0.5D;
            boolean south = fracZ >= 0.5D;

            // Map quadrants to which corner gets the 90° edge.
            // Based on createNorthWedgeShape:
            //  - FACING.NORTH  -> right angle at NW
            //  - FACING.EAST   -> right angle at NE
            //  - FACING.SOUTH  -> right angle at SE
            //  - FACING.WEST   -> right angle at SW
            if (!east && !south) {
                // NW quadrant
                return Direction.NORTH;
            } else if (east && !south) {
                // NE quadrant
                return Direction.EAST;
            } else if (east && south) {
                // SE quadrant
                return Direction.SOUTH;
            } else {
                // SW quadrant
                return Direction.WEST;
            }
        } else {
            // Placing on a vertical face? Keep the old "away from player" logic.
            return ctx.getHorizontalDirection().getOpposite();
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
    public VoxelShape getShape(BlockState state,
                                      BlockGetter world,
                                      BlockPos pos,
                                      CollisionContext context) {
        return SHAPES.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state,
                                        BlockGetter world,
                                        BlockPos pos,
                                        CollisionContext context) {
        return SHAPES.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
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
