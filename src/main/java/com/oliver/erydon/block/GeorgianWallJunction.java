package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;

/** Level arms that actually meet the centre of an inclined Georgian wall. */
public final class GeorgianWallJunction {
    // The deepest recess across the 6.5 px bottom course is 4.752 px on the fluted round shaft.
    public static final int COLUMN_REACH = 5;

    private GeorgianWallJunction() {}

    public record Arms(int rails, int columns, int pairedPiers, int foreign) {
        public Arms(int rails, int columns) {
            this(rails, columns, 0, 0);
        }

        Arms forSlope(GeorgianWallSlopeResolver.Mode mode, boolean pier) {
            // Keep the true axial exit even with piers off. Otherwise an open-end cap overlaps the next wall.
            int visible = levelArms(rails, mode, pier || columns != 0 || mode.variant() != GeorgianWallSlopeResolver.Variant.REGULAR);
            return new Arms(visible, visible & columns);
        }
    }

    public static Arms slopeArms(BlockGetter world, BlockPos pos, BlockState state, GeorgianWallSlopeResolver.Mode mode) {
        return connections(world, pos, state).forSlope(mode, hasPier(state, mode));
    }

    public static int levelArms(BlockGetter world, BlockPos pos, BlockState state, GeorgianWallSlopeResolver.Mode mode) {
        return slopeArms(world, pos, state, mode).rails();
    }

    /** Inclines use their existing UP bit to distinguish the ordinary post from a joint pier. */
    public static boolean hasPier(BlockState state, GeorgianWallSlopeResolver.Mode mode) {
        return mode.isSlope() && !state.getValue(DiagonalWallBlock.UP);
    }

    // An old save can have a starting-pier marker one flat cell beyond the actual joint.
    // Inspect the rail route so this also works on the first recalc, in either visit order.
    static boolean besideSlopeJoint(BlockGetter world, BlockPos pos, int rails) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if ((rails & bit(side)) != 0 && hasLevelArm(world, pos.relative(side), bit(side.getOpposite()))) return true;
            if ((rails & diagonalBit(side)) != 0 && hasLevelArm(world,
                    pos.relative(side).relative(side.getClockWise()), diagonalBit(side.getOpposite()))) return true;
        }
        return false;
    }

    private static boolean hasLevelArm(BlockGetter world, BlockPos pos, int arm) {
        BlockState state = GeorgianWallSlopeResolver.loadedState(world, pos);
        var mode = GeorgianWallSlopeResolver.resolve(world, state, pos);
        return mode.isSlope() && (levelArms(railConnections(world, pos, state), mode, true) & arm) != 0;
    }

    static int railConnections(BlockGetter world, BlockPos pos) {
        return railConnections(world, pos, GeorgianWallSlopeResolver.loadedState(world, pos));
    }

    static int railConnections(BlockGetter world, BlockPos pos, BlockState state) {
        return connections(world, pos, state).rails();
    }

    private static Arms connections(BlockGetter world, BlockPos pos, BlockState state) {
        int rails = 0, columns = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState neighbour = GeorgianWallSlopeResolver.loadedState(world, pos.relative(side));
            if (DiagonalWallBlock.sameStyle(state, neighbour)) rails |= bit(side);
            else if (isColumn(neighbour)) columns |= bit(side);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Direction next = side.getClockWise();
            if ((rails & (bit(side) | bit(next))) == 0
                    && GeorgianWallSlopeResolver.isWall(world, pos.relative(side).relative(next), state)
                    && !GeorgianWallSlopeResolver.turnsThroughLanding(world, pos.relative(side), side.getOpposite(), next, state)
                    && !GeorgianWallSlopeResolver.turnsThroughLanding(world, pos.relative(next), next.getOpposite(), side, state)) {
                rails |= diagonalBit(side);
            }
        }
        return withColumnEnds(rails, columns);
    }

    // A column terminates a level arm but cannot displace an actual diagonal wall,
    // form an incline, or become part of a wall cluster.
    static Arms withColumnEnds(int rails, int columns) {
        int diagonal = rails >>> 4;
        int occupied = diagonal | ((diagonal << 1) & 15) | (diagonal >>> 3);
        int ends = columns & ~occupied;
        return new Arms(rails | ends, ends);
    }

    private static boolean isColumn(BlockState state) {
        return state.getBlock() instanceof ColumnBlock && !(state.getBlock() instanceof CircularPilasterBlock);
    }

    public static int flatColumnEnds(BlockGetter world, BlockPos pos, BlockState state) {
        return flatEnds(world, pos, state).columns();
    }

    /** Real wall neighbours share a baluster. Masonry and recessed columns end the rail instead. */
    public static Arms flatEnds(BlockGetter world, BlockPos pos, BlockState state) {
        if (world == EmptyBlockGetter.INSTANCE
                || world instanceof ServerLevel server && !server.getServer().isSameThread()) return new Arms(0, 0);
        int closed = 0, columns = 0, paired = 0, foreign = 0;
        // Only level piers carry a tall cardinal marker. Reuse the same neighbour
        // read so a short bay between adjacent piers costs no extra world lookups.
        boolean pier = DiagonalWallBlock.hasTallCardinal(state);
        for (int bits = flatArms(state); bits != 0; bits &= bits - 1) {
            int index = Integer.numberOfTrailingZeros(bits);
            Direction side = Direction.from2DDataValue(index & 3);
            BlockPos target = pos.relative(side);
            if (index >= 4) target = target.relative(side.getClockWise());
            BlockState neighbour = GeorgianWallSlopeResolver.loadedState(world, target);
            if (neighbour.getBlock() instanceof DiagonalWallBlock) {
                // Older saves may still have mixed side flags. Hide these until the next refresh.
                if (!DiagonalWallBlock.sameStyle(state, neighbour)) {
                    foreign |= 1 << index;
                    continue;
                }
                if (pier && index < 4 && DiagonalWallBlock.hasTallCardinal(neighbour)) paired |= 1 << index;
                continue;
            }
            closed |= 1 << index;
            if (index < 4 && isColumn(neighbour)) columns |= bit(side);
        }
        return new Arms(closed, columns, paired, foreign);
    }

    public static int closedFlightEnds(BlockGetter world, BlockPos pos, GeorgianWallSlopeResolver.Mode mode, BlockState state) {
        if (mode.isJunction() || !mode.isSlope()) return 0;
        int ends = 0;
        if (hasUphillIncline(mode) && !GeorgianWallSlopeResolver.isWall(world,
                GeorgianWallSlopeResolver.uphillNeighbourPos(pos, mode), state)) ends |= bit(mode.uphill());
        if (hasDownhillIncline(mode) && !GeorgianWallSlopeResolver.isWall(world,
                GeorgianWallSlopeResolver.downhillNeighbourPos(pos, mode), state)) ends |= bit(mode.uphill().getOpposite());
        return ends;
    }

    public static int levelArms(BlockState state, GeorgianWallSlopeResolver.Mode mode) {
        return levelArms(flatArms(state), mode, hasPier(state, mode));
    }

    public static int flatArms(BlockState state) {
        int arms = 0;
        if (state.getValue(DiagonalWallBlock.NORTH_WALL) != WallSide.NONE) arms |= bit(Direction.NORTH);
        if (state.getValue(DiagonalWallBlock.EAST_WALL) != WallSide.NONE) arms |= bit(Direction.EAST);
        if (state.getValue(DiagonalWallBlock.SOUTH_WALL) != WallSide.NONE) arms |= bit(Direction.SOUTH);
        if (state.getValue(DiagonalWallBlock.WEST_WALL) != WallSide.NONE) arms |= bit(Direction.WEST);
        if (state.getValue(DiagonalWallBlock.NORTH_EAST)) arms |= diagonalBit(Direction.NORTH);
        if (state.getValue(DiagonalWallBlock.SOUTH_EAST)) arms |= diagonalBit(Direction.EAST);
        if (state.getValue(DiagonalWallBlock.SOUTH_WEST)) arms |= diagonalBit(Direction.SOUTH);
        if (state.getValue(DiagonalWallBlock.NORTH_WEST)) arms |= diagonalBit(Direction.WEST);

        return arms;
    }

    static int levelArms(int arms, GeorgianWallSlopeResolver.Mode mode, boolean pier) {
        if (mode.isJunction()) {
            for (Direction outward : Direction.Plane.HORIZONTAL) {
                if (mode.flight(outward).isSlope()) arms &= ~bit(outward);
            }
            return arms;
        }
        int uphill = bit(mode.uphill());
        int downhill = bit(mode.uphill().getOpposite());
        // Ordinary straight runs keep their full authored models and handoffs.
        if (!pier && (arms & ~(uphill | downhill)) == 0) return 0;
        if (centreRise(mode) != 0) return arms & ~(uphill | downhill);
        if (hasUphillIncline(mode)) arms &= ~uphill;
        if (hasDownhillIncline(mode)) arms &= ~downhill;
        return arms;
    }

    /** Pixel offset of the middle post on a continuous shallow flight. */
    public static int centreRise(GeorgianWallSlopeResolver.Mode mode) {
        if (mode.profile() != GeorgianWallSlopeResolver.Profile.SHALLOW_27
                || mode.variant() != GeorgianWallSlopeResolver.Variant.REGULAR) return 0;
        return mode.part() == GeorgianWallSlopeResolver.Part.LOWER ? 4 : -4;
    }

    /** A single axial level exit allows the whole landing to keep the 1:2 pitch. */
    public static boolean straightShallowExit(GeorgianWallSlopeResolver.Mode mode, int rails, int columns, boolean pier) {
        if (pier || columns != 0 || mode.isJunction()
                || mode.profile() != GeorgianWallSlopeResolver.Profile.SHALLOW_27) return false;
        return switch (mode.variant()) {
            case ONRAMP -> mode.part() == GeorgianWallSlopeResolver.Part.LOWER
                    && rails == bit(mode.uphill().getOpposite());
            case OFFRAMP -> mode.part() == GeorgianWallSlopeResolver.Part.UPPER
                    && rails == bit(mode.uphill());
            case REGULAR -> false;
        };
    }

    public static boolean hasShallowLandingFiller(GeorgianWallSlopeResolver.Mode mode, int arms) {
        return mode.profile() == GeorgianWallSlopeResolver.Profile.SHALLOW_27
                && mode.variant() == GeorgianWallSlopeResolver.Variant.OFFRAMP
                && (arms & bit(mode.uphill())) != 0;
    }

    public static boolean hasUphillIncline(GeorgianWallSlopeResolver.Mode mode) {
        return mode.profile() == GeorgianWallSlopeResolver.Profile.SHALLOW_27
                ? mode.part() == GeorgianWallSlopeResolver.Part.LOWER
                : mode.variant() != GeorgianWallSlopeResolver.Variant.OFFRAMP;
    }

    public static boolean hasDownhillIncline(GeorgianWallSlopeResolver.Mode mode) {
        return mode.profile() == GeorgianWallSlopeResolver.Profile.SHALLOW_27
                ? mode.part() == GeorgianWallSlopeResolver.Part.UPPER
                : mode.variant() != GeorgianWallSlopeResolver.Variant.ONRAMP;
    }

    public static int bit(Direction direction) {
        return 1 << direction.get2DDataValue();
    }

    /** The diagonal between this cardinal and its clockwise neighbour. */
    public static int diagonalBit(Direction direction) {
        return bit(direction) << 4;
    }
}
