package com.oliver.erydon.block;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;


public class SlopeVerticalShallowBroadBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends SlopeVerticalShallowBroadBlock> codec() {
        return simpleCodec(SlopeVerticalShallowBroadBlock::new);
    }


    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Handedness> HAND = EnumProperty.create("hand", Handedness.class);
    public static final BooleanProperty WATERLOGGED = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

    // Right-hand shapes for each facing
    private static final VoxelShape NORTH_RIGHT_SHAPE;
    private static final VoxelShape EAST_RIGHT_SHAPE;
    private static final VoxelShape SOUTH_RIGHT_SHAPE;
    private static final VoxelShape WEST_RIGHT_SHAPE;

    // Left-hand shapes for each facing
    private static final VoxelShape NORTH_LEFT_SHAPE;
    private static final VoxelShape EAST_LEFT_SHAPE;
    private static final VoxelShape SOUTH_LEFT_SHAPE;
    private static final VoxelShape WEST_LEFT_SHAPE;

    public SlopeVerticalShallowBroadBlock(BlockBehaviour.Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HAND, Handedness.RIGHT)
                .setValue(WATERLOGGED, false));
    }

    /**
     * Base right-hand footprint for the broad 22.5° segment, in a NORTH-facing frame.
     *
     * This is essentially:
     *  - a full-height rectangle from X = 0 .. 0.5 across all Z
     *  - plus a wedge from X = 0.5 outwards, whose width linearly decreases to 0 at Z = 1
     *
     * Again we use 16 evenly spaced slices in Z.
     */
    private static VoxelShape createRightBroadBaseShape() {
        // Core rectangular body (0 <= X <= 0.5 across full Z)
        VoxelShape shape = Shapes.box(0.0, 0.0, 0.0, 0.5, 1.0, 1.0);

        int steps = 16;
        for (int i = 0; i < steps; i++) {
            double zMin = i / 16.0;
            double zMax = (i + 1) / 16.0;

            double xMin = 0.5;
            // Extra width shrinks linearly from 0.5 -> 0 as Z goes 0 -> 1
            // Cover the leading edge of each slice, including the visible acute tip.
            double xMax = 0.5 + 0.5 * (1.0 - zMin);
            if (xMax <= xMin) continue;

            shape = Shapes.or(shape,
                    Shapes.box(xMin, 0.0, zMin, xMax, 1.0, zMax));
        }

        return shape;
    }

    /**
     * Mirrors a shape along the Z axis (0..1 -> 1..0), used to create left-hand variants.
     */
    private static VoxelShape mirrorAlongZ(VoxelShape original) {
        final VoxelShape[] result = {Shapes.empty()};
        original.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            result[0] = Shapes.or(result[0],
                    Shapes.box(
                            minX,
                            minY,
                            1.0 - maxZ,
                            maxX,
                            maxY,
                            1.0 - minZ
                    ));
        });
        return result[0];
    }

    /**
     * Rotates a NORTH-oriented shape into another horizontal facing.
     */
    private static VoxelShape rotateShape(Direction from, Direction to, VoxelShape shape) {
        if (from == to) return shape;

        VoxelShape[] buffer = new VoxelShape[]{shape};
        int times = (to.get2DDataValue() - from.get2DDataValue() + 4) % 4;

        for (int i = 0; i < times; i++) {
            final VoxelShape[] rotatedHolder = {Shapes.empty()};
            buffer[0].forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
                rotatedHolder[0] = Shapes.or(rotatedHolder[0],
                        Shapes.box(
                                1.0 - maxZ, minY, minX,
                                1.0 - minZ, maxY, maxX
                        ));
            });
            buffer[0] = rotatedHolder[0];
        }

        return buffer[0];
    }

    static {
        // Base right-hand broad wedge, facing NORTH
        VoxelShape rightBase = createRightBroadBaseShape();
        // Left-hand is mirrored along Z
        VoxelShape leftBase = mirrorAlongZ(rightBase);

        // Right-hand rotated variants
        NORTH_RIGHT_SHAPE = rightBase;
        EAST_RIGHT_SHAPE  = rotateShape(Direction.NORTH, Direction.EAST, rightBase);
        SOUTH_RIGHT_SHAPE = rotateShape(Direction.NORTH, Direction.SOUTH, rightBase);
        WEST_RIGHT_SHAPE  = rotateShape(Direction.NORTH, Direction.WEST, rightBase);

        // Left-hand rotated variants
        NORTH_LEFT_SHAPE = leftBase;
        EAST_LEFT_SHAPE  = rotateShape(Direction.NORTH, Direction.EAST, leftBase);
        SOUTH_LEFT_SHAPE = rotateShape(Direction.NORTH, Direction.SOUTH, leftBase);
        WEST_LEFT_SHAPE  = rotateShape(Direction.NORTH, Direction.WEST, leftBase);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HAND, WATERLOGGED);
    }
    @Nullable
@Override
public BlockState getStateForPlacement(BlockPlaceContext ctx) {
    Direction side = ctx.getClickedFace();
    Direction facing;
    Handedness hand;
    boolean waterlogged = ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER;

    // Special logic only when placing on a horizontal face (top/bottom)
    if (side == Direction.UP || side == Direction.DOWN) {
        Vec3 hit = ctx.getClickLocation();

        // Fractional coordinates within the target block: 0..1
        // x: 0 = west, 1 = east
        // z: 0 = north, 1 = south
        double fracX = hit.x - Math.floor(hit.x);
        double fracZ = hit.z - Math.floor(hit.z);

        boolean east  = fracX >= 0.5D;
        boolean south = fracZ >= 0.5D;

        // Which corner (quadrant) did we click?
        // This defines the corner where the right-angled base corner must end up.
        Direction quadrantDir;
        if (!east && !south) {
            quadrantDir = Direction.NORTH; // NW corner
        } else if (east && !south) {
            quadrantDir = Direction.EAST;  // NE corner
        } else if (east && south) {
            quadrantDir = Direction.SOUTH; // SE corner
        } else {
            quadrantDir = Direction.WEST;  // SW corner
        }

        // Decide if the click was on the "left" or "right" side of the block
        // relative to the player's facing.
        Direction playerFacing = ctx.getHorizontalDirection();
        boolean leftClick;

        switch (playerFacing) {
            case NORTH -> {
                // Looking north: left side is west (low X)
                leftClick = fracX < 0.5D;
            }
            case SOUTH -> {
                // Looking south: left side is east (high X)
                leftClick = fracX >= 0.5D;
            }
            case EAST -> {
                // Looking east: left side is north (low Z)
                leftClick = fracZ < 0.5D;
            }
            case WEST -> {
                // Looking west: left side is south (high Z)
                leftClick = fracZ >= 0.5D;
            }
            default -> leftClick = false;
        }

        if (!leftClick) {
            // Right-hand: facing matches the quadrant we clicked.
            hand = Handedness.RIGHT;
            facing = quadrantDir;
        } else {
            // Left-hand: spin facing clockwise so left-hand reference corner
            // still lands in the clicked quadrant.
            hand = Handedness.LEFT;
            facing = rotateClockwise(quadrantDir);
        }

    } else {
        // Placing on a vertical face: face away from the player, default RIGHT.
        facing = ctx.getHorizontalDirection().getOpposite();
        hand = Handedness.RIGHT;
    }

    return this.defaultBlockState()
            .setValue(FACING, facing)
            .setValue(HAND, hand)
            .setValue(WATERLOGGED, waterlogged);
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
        if (mirror == Mirror.NONE) return state;
        Direction facing = state.getValue(FACING);
        Handedness mirroredHand = swapHandedness(state.getValue(HAND));
        Direction mirroredFacing = switch (mirror) {
            case LEFT_RIGHT -> facing.getAxis() == Direction.Axis.X ? facing.getOpposite() : facing;
            case FRONT_BACK -> facing.getAxis() == Direction.Axis.Z ? facing.getOpposite() : facing;
            case NONE -> facing;
        };

        return state.setValue(FACING, mirroredFacing).setValue(HAND, mirroredHand);
    }

    @Override
    public VoxelShape getShape(BlockState state,
                                      BlockGetter world,
                                      BlockPos pos,
                                      CollisionContext context) {
        Handedness hand = state.getValue(HAND);
        Direction facing = state.getValue(FACING);

        return switch (hand) {
            case LEFT -> switch (facing) {
                case EAST  -> EAST_LEFT_SHAPE;
                case SOUTH -> SOUTH_LEFT_SHAPE;
                case WEST  -> WEST_LEFT_SHAPE;
                default    -> NORTH_LEFT_SHAPE;
            };
            case RIGHT -> switch (facing) {
                case EAST  -> EAST_RIGHT_SHAPE;
                case SOUTH -> SOUTH_RIGHT_SHAPE;
                case WEST  -> WEST_RIGHT_SHAPE;
                default    -> NORTH_RIGHT_SHAPE;
            };
        };
    }

    

    private static Direction rotateClockwise(Direction dir) {
        return switch (dir) {
            case NORTH -> Direction.EAST;
            case EAST  -> Direction.SOUTH;
            case SOUTH -> Direction.WEST;
            case WEST  -> Direction.NORTH;
            default    -> dir;
        };
    }

    private static Handedness swapHandedness(Handedness hand) {
        return hand == Handedness.LEFT ? Handedness.RIGHT : Handedness.LEFT;
    }

public enum Handedness implements StringRepresentable {
        LEFT("left"),
        RIGHT("right");

        private final String name;

        Handedness(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }
}
