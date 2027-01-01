package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;

/** The plane underneath the square foot of a slope joint. Heights are relative to the wall cell. */
public record GeorgianWallPierFooting(float rise, float highEdge, Direction uphill, StairsShape turn) {
    public static final GeorgianWallPierFooting FLAT = new GeorgianWallPierFooting(0, 0, Direction.NORTH, StairsShape.STRAIGHT);
    private static final GeorgianWallPierFooting SLAB = new GeorgianWallPierFooting(0, -.5F, Direction.NORTH, StairsShape.STRAIGHT);
    private static final GeorgianWallPierFooting[][][] INCLINES = inclines();

    private static GeorgianWallPierFooting[][][] inclines() {
        StairsShape[] turns = StairsShape.values();
        var values = new GeorgianWallPierFooting[3][4][turns.length];
        for (int grade = 0; grade < 3; grade++) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (StairsShape turn : turns) {
                    values[grade][facing.get2DDataValue()][turn.ordinal()] =
                            new GeorgianWallPierFooting(grade == 0 ? 1 : .5F, grade == 2 ? -.5F : 0, facing, turn);
                }
            }
        }
        return values;
    }

    public static GeorgianWallPierFooting at(BlockGetter world, BlockPos pos, GeorgianWallSlopeResolver.Mode mode) {
        BlockState state = GeorgianWallSlopeResolver.loadedState(world, pos.below());
        var support = GeorgianWallSupport.of(state);
        if (support == GeorgianWallSupport.OTHER || support == GeorgianWallSupport.INVERTED) {
            boolean half = state.getBlock() instanceof SlabBlock ? state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM
                    : mode.profile() == GeorgianWallSlopeResolver.Profile.SHALLOW_27
                    && mode.part() == GeorgianWallSlopeResolver.Part.UPPER;
            return half ? SLAB : FLAT;
        }
        var turn = GeorgianWallSupport.turn(state);
        // A framed inner fold uses the lower of the two meeting sheets.
        if (state.getBlock() instanceof GlazingSlopeBlock || state.getBlock() instanceof GlazingShallowSlopeBlock) {
            turn = switch (turn) {
                case INNER_LEFT -> StairsShape.OUTER_LEFT;
                case INNER_RIGHT -> StairsShape.OUTER_RIGHT;
                case OUTER_LEFT -> StairsShape.INNER_LEFT;
                case OUTER_RIGHT -> StairsShape.INNER_RIGHT;
                default -> turn;
            };
        }
        int grade = support == GeorgianWallSupport.STEEP ? 0 : support == GeorgianWallSupport.SHALLOW_LOWER ? 2 : 1;
        return INCLINES[grade][GeorgianWallSupport.uphillFacing(state).get2DDataValue()][turn.ordinal()];
    }

    public float height(float x, float z) {
        float distance = downhillDistance(uphill, x, z);
        if (turn != StairsShape.STRAIGHT) {
            boolean left = turn == StairsShape.INNER_LEFT || turn == StairsShape.OUTER_LEFT;
            Direction other = left ? uphill.getCounterClockWise() : uphill.getClockWise();
            float adjacent = downhillDistance(other, x, z);
            distance = turn == StairsShape.INNER_LEFT || turn == StairsShape.INNER_RIGHT
                    ? Math.min(distance, adjacent) : Math.max(distance, adjacent);
        }
        return highEdge - rise * distance;
    }

    private static float downhillDistance(Direction uphill, float x, float z) {
        return switch (uphill) {
            case NORTH -> z;
            case EAST -> 1 - x;
            case SOUTH -> 1 - z;
            case WEST -> x;
            default -> throw new IllegalArgumentException("A Georgian wall footing needs a horizontal facing");
        };
    }
}
