package com.oliver.erydon.block;

import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** Place and remove masonry around the same rail. Compare the resolved profile and its visible arms. */
final class GeorgianWallObstructionChecks {
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final List<Block> OBSTACLES = List.of(Blocks.STONE_BRICKS, Blocks.STONE_STAIRS,
            Blocks.SMOOTH_STONE_SLAB, Blocks.STONE_BRICK_WALL);
    private record Route(GeorgianWallSlopeResolver.Mode mode, int levelArms) {}

    static int verify(ServerLevel world, DiagonalWallBlock wall, BiConsumer<Boolean, String> check) {
        int layouts = 0;
        for (int f = 0; f < 4; f++) {
            Direction facing = FACINGS.get(f);
            for (int pitch = 0; pitch < 2; pitch++) {
                List<Integer> masks = List.of(1, 2, 6, 8);
                for (int i = 0; i < masks.size(); i++) {
                    var base = new BlockPos(8 + 64 * f + 12 * i, 4, 528 + 20 * pitch);
                    flight(world, wall, base, facing, pitch == 0, masks.get(i), check);
                    layouts++;
                }
            }
            for (int i = 0; i < 9; i++) {
                flat(world, wall, new BlockPos(8 + 80 * f + 8 * i, 4, 580), facing, i, check);
                layouts++;
            }
        }
        return layouts;
    }

    private static void flight(ServerLevel world, DiagonalWallBlock wall, BlockPos base, Direction uphill,
                               boolean shallow, int mask, BiConsumer<Boolean, String> check) {
        Map<BlockPos, BlockState> supports = new LinkedHashMap<>();
        BlockPos[] run = GeorgianWallGallery.flight(supports, base, uphill, shallow, true);
        GeorgianWallGallery.addBranches(supports, run[0], uphill, true, mask);
        GeorgianWallGallery.addBranches(supports, run[3], uphill, false, mask);
        supports.put(run[1].relative(uphill.getClockWise()), Blocks.SMOOTH_STONE.defaultBlockState());
        supports.put(run[2].relative(uphill.getCounterClockWise()), Blocks.SMOOTH_STONE.defaultBlockState());
        Set<BlockPos> barriers = new LinkedHashSet<>();
        for (BlockPos pos : run) {
            for (Direction dir : FACINGS) {
                barriers.add(pos.relative(dir));
                barriers.add(pos.relative(dir).relative(dir.getClockWise()));
            }
        }
        for (BlockPos pos : supports.keySet()) {
            barriers.remove(pos);
            barriers.remove(pos.below());
        }
        for (BlockPos pos : barriers) world.removeBlock(pos, false);
        GeorgianWallGallery.placeLayout(world, wall, supports, false);
        List<Route> clean = routes(world, run);
        for (int i = 0; i < 4; i++) {
            Route corner = clean.get(i);
            check.accept(corner.mode.isSlope() && corner.mode.uphill() == uphill,
                    "expected incline before adding obstacles at " + run[i]);
        }
        if (mask == 8) {
            for (int end : new int[]{0, 3}) {
                Direction forward = end == 0 ? uphill.getOpposite() : uphill;
                Direction left = uphill.getCounterClockWise();
                Direction diagonal = forward.getClockWise() == left ? forward : left;
                check.accept((clean.get(end).levelArms & GeorgianWallJunction.diagonalBit(diagonal)) != 0,
                        "true diagonal landing was absent before adding masonry at " + run[end]);
            }
        }
        for (Block block : OBSTACLES) {
            for (BlockPos pos : barriers) world.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
            compare(world, run, clean, block + " beside railing", check);
            recalc(world, wall, base, supports.keySet(), check);
            compare(world, run, clean, block + " after recalc", check);
            for (BlockPos pos : barriers) world.removeBlock(pos, false);
            compare(world, run, clean, block + " removed", check);
        }
        Map<BlockPos, BlockState> bystanders = new LinkedHashMap<>();
        for (int end : new int[]{0, 3}) {
            // A nearby piece of Georgian railing on a higher, misaligned flight is a different run.
            Direction outward = end == 0 ? uphill.getOpposite() : uphill;
            BlockPos otherFlight = run[end].relative(outward).above(2);
            bystanders.put(otherFlight, Blocks.STONE_STAIRS.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, uphill.getClockWise()));
        }
        GeorgianWallGallery.placeLayout(world, wall, bystanders, false);
        compare(world, run, clean, "unrelated nearby Georgian flight", check);
        for (BlockPos other : bystanders.keySet()) {
            world.removeBlock(other, false);
            world.removeBlock(other.below(), false);
        }
        compare(world, run, clean, "unrelated nearby Georgian flight removed", check);
        // Leave the masonry case visible to somebody inspecting the gallery.
        for (BlockPos pos : barriers) world.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static List<Route> routes(ServerLevel world, BlockPos[] positions) {
        List<Route> result = new ArrayList<>(positions.length);
        for (BlockPos pos : positions) {
            BlockState state = world.getBlockState(pos);
            var mode = GeorgianWallSlopeResolver.resolve(world, state, pos);
            result.add(new Route(mode, mode.isSlope() ? GeorgianWallJunction.levelArms(world, pos, state, mode) : 0));
        }
        return result;
    }

    private static void compare(ServerLevel world, BlockPos[] run, List<Route> expected, String change,
                                BiConsumer<Boolean, String> check) {
        var actual = routes(world, run);
        for (int i = 0; i < run.length; i++) {
            check.accept(expected.get(i).equals(actual.get(i)),
                    change + " altered railing at " + run[i] + ", expected " + expected.get(i) + ", got " + actual.get(i));
        }
    }

    static void recalc(ServerLevel world, DiagonalWallBlock wall, BlockPos seed,
                       Set<BlockPos> members, BiConsumer<Boolean, String> check) {
        loadNeighbours(world, members);
        var result = ClusterRecalcSafety.run(world, () -> wall.recalcCluster(world, seed));
        check.accept(result.recalculated() && result.positions().containsAll(members),
                "obstructed recalc missed railing at " + seed);
    }

    static void loadNeighbours(ServerLevel world, Set<BlockPos> members) {
        for (BlockPos pos : members) {
            for (int dx : new int[]{-2, 2}) for (int dz : new int[]{-2, 2}) {
                world.getChunk((pos.getX() + dx) >> 4, (pos.getZ() + dz) >> 4);
            }
        }
    }

    private static void flat(ServerLevel world, DiagonalWallBlock wall, BlockPos center, Direction front, int kind,
                             BiConsumer<Boolean, String> check) {
        Direction side = front.getClockWise();
        BlockPos straight = center.relative(front);
        BlockPos diagonal = straight.relative(side);
        Map<BlockPos, BlockState> supports = new LinkedHashMap<>();
        List<BlockPos> neighbours = switch (kind) {
            case 0 -> List.of(straight, center.relative(front.getOpposite()));
            case 1 -> List.of(straight, center.relative(side));
            case 2 -> List.of(straight, center.relative(side), center.relative(front.getOpposite()));
            case 3 -> List.of(diagonal, center.relative(front.getOpposite()).relative(side.getOpposite()));
            case 4, 7 -> List.of(diagonal);
            case 5 -> List.of(straight);
            default -> List.of();
        };
        supports.put(center, Blocks.SMOOTH_STONE.defaultBlockState());
        for (BlockPos p : neighbours) supports.put(p, Blocks.SMOOTH_STONE.defaultBlockState());
        BlockPos masonry = switch (kind) {
            case 3, 4 -> straight;
            case 5 -> center.relative(front.getOpposite());
            case 7, 8 -> center.relative(front.getOpposite()).relative(side.getOpposite());
            default -> center.relative(side.getOpposite());
        };
        world.removeBlock(masonry, false);
        GeorgianWallGallery.placeLayout(world, wall, supports, false);
        int clean = flatMask(world.getBlockState(center));
        int expected = switch (kind) {
            case 5 -> clean | GeorgianWallJunction.bit(front.getOpposite());
            case 6 -> clean | GeorgianWallJunction.bit(side.getOpposite());
            case 7, 8 -> clean | GeorgianWallJunction.diagonalBit(front.getOpposite());
            default -> clean;
        };
        if (kind == 4) check.accept((clean & GeorgianWallJunction.diagonalBit(front)) != 0,
                "single diagonal missing before masonry at " + center);
        for (Block block : List.of(Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE)) {
            world.setBlock(masonry, block.defaultBlockState(), Block.UPDATE_ALL);
            check.accept(flatMask(world.getBlockState(center)) == expected,
                    "masonry changed flat route " + kind + " at " + center);
            recalc(world, wall, center, supports.keySet(), check);
            check.accept(flatMask(world.getBlockState(center)) == expected,
                    "masonry recalc changed flat route " + kind + " at " + center);
            world.removeBlock(masonry, false);
            check.accept(flatMask(world.getBlockState(center)) == clean,
                    "removing masonry changed flat route " + kind + " at " + center);
        }
        world.setBlock(masonry, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static int flatMask(BlockState state) {
        int mask = 0;
        if (state.getValue(BlockStateProperties.NORTH_WALL) != WallSide.NONE) mask |= GeorgianWallJunction.bit(Direction.NORTH);
        if (state.getValue(BlockStateProperties.EAST_WALL) != WallSide.NONE) mask |= GeorgianWallJunction.bit(Direction.EAST);
        if (state.getValue(BlockStateProperties.SOUTH_WALL) != WallSide.NONE) mask |= GeorgianWallJunction.bit(Direction.SOUTH);
        if (state.getValue(BlockStateProperties.WEST_WALL) != WallSide.NONE) mask |= GeorgianWallJunction.bit(Direction.WEST);
        if (state.getValue(DiagonalWallBlock.NORTH_EAST)) mask |= GeorgianWallJunction.diagonalBit(Direction.NORTH);
        if (state.getValue(DiagonalWallBlock.SOUTH_EAST)) mask |= GeorgianWallJunction.diagonalBit(Direction.EAST);
        if (state.getValue(DiagonalWallBlock.SOUTH_WEST)) mask |= GeorgianWallJunction.diagonalBit(Direction.SOUTH);
        if (state.getValue(DiagonalWallBlock.NORTH_WEST)) mask |= GeorgianWallJunction.diagonalBit(Direction.WEST);
        return mask;
    }
}
