package com.oliver.erydon.block;

import com.oliver.erydon.state.ClusterManualLockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.storage.DimensionDataStorage;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.oliver.erydon.block.AlcoveBlock.*;

/**
 * Actual placement/removal and neighbour callbacks against disposable, memory-only worlds.
 * This intentionally does not boot a server, render, load chunks, or read/write a save.
 * Queued notifications are a bounded test driver, not a reproduction of WorldChunk's
 * exact callback ordering, lighting, packet delivery, fluid ticks, or redstone machinery.
 * Operation timings include this driver's instrumentation and are advisory, not an FPS
 * benchmark or a time-based test assertion. Reuse unchanged for before/after captures.
 */
public final class AlcoveUpdateRegressionChecks {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int MAX_READS_PER_OPERATION = 2_000_000;
    private static final int MAX_WRITES_PER_OPERATION = 20_000;
    private static final int MAX_NOTIFICATIONS_PER_OPERATION = 120_000;
    private static final int WARMUPS = 1;
    private static final int SAMPLES = 3;

    private AlcoveUpdateRegressionChecks() { }

    /** Called after Minecraft bootstrap by the existing headless alcove launch probe. */
    public static int run() throws Exception {
        List<Profile> profiles = new ArrayList<>();
        profiles.add(new Profile("plain-stone", Blocks.STONE));
        for (GeometryProfile geometry : GeometryProfile.values()) {
            profiles.add(new Profile(geometry.name().toLowerCase(Locale.ROOT),
                    new AlcoveBlock(BlockBehaviour.Properties.of().noOcclusion(), 3, geometry)));
        }
        List<Size> sizes = new ArrayList<>(List.of(new Size(1, 1), new Size(3, 3), new Size(12, 4)));
        if (Boolean.getBoolean("erydon.alcove_test.extendedUpdateTiming")) sizes.add(new Size(24, 8));

        int cases = 0;
        for (Profile profile : profiles) for (Size size : sizes) {
            List<Measurement> removals = new ArrayList<>(), placements = new ArrayList<>();
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                // End removal can split a vertical component; an interior hole can leave
                // all four removal seeds in one connected component. Both matter here.
                int[] columns = size.width() == 1 ? new int[]{0} : new int[]{0, size.width() / 2};
                for (int column : columns) for (int sample = -WARMUPS; sample < SAMPLES; sample++) {
                    MemoryWorld world = world();
                    seedWall(world, profile.block(), size, facing);
                    BlockPos target = position(facing, column, size.height() / 2);

                    world.resetMetrics();
                    long started = System.nanoTime();
                    require(world.removeBlock(target, false), "Removal did not change its target");
                    Measurement removal = world.measurement(System.nanoTime() - started);
                    assertLayout(world, profile, size, facing, target);
                    require(world.replacedCallbacks > 0 && world.neighbourShapeCallbacks > 0,
                            "Removal bypassed real block callbacks");

                    world.resetMetrics();
                    started = System.nanoTime();
                    var context = new DirectionalPlaceContext(world, target, facing.getOpposite(),
                            ItemStack.EMPTY, Direction.UP) {
                        @Override public Direction getHorizontalDirection() { return facing.getOpposite(); }
                    };
                    BlockState placed = profile.block().getStateForPlacement(context);
                    require(placed != null && world.setBlock(target, placed, Block.UPDATE_ALL),
                            "Placement did not restore its target");
                    Measurement placement = world.measurement(System.nanoTime() - started);
                    assertLayout(world, profile, size, facing, null);
                    require(world.addedCallbacks > 0 && world.neighbourShapeCallbacks > 0,
                            "Placement bypassed real block callbacks");
                    if (sample >= 0) {
                        removals.add(removal);
                        placements.add(placement);
                    }
                    cases++;
                }
            }
            System.out.println("ERYDON_ALCOVE_UPDATE_TIMING style=" + profile.name()
                    + " size=" + size.width() + "x" + size.height()
                    + " measuredOperations=" + removals.size()
                    + " remove=" + summarize(removals) + " place=" + summarize(placements));
        }
        System.out.println("ERYDON_ALCOVE_UPDATES_OK: " + cases
                + " remove/replace pairs; real callbacks, all three styles and plain stone,"
                + " four facings, end/interior holes; advisory in-memory timing only");
        return cases;
    }

    private static void seedWall(MemoryWorld world, Block block, Size size, Direction facing) {
        for (int y = 0; y < size.height(); y++) for (int x = 0; x < size.width(); x++) {
            world.states.put(position(facing, x, y), expected(block, size, facing, x, y, null));
        }
    }

    private static void assertLayout(MemoryWorld world, Profile profile, Size size, Direction facing,
                                     BlockPos hole) {
        int expectedCount = size.width() * size.height() - (hole == null ? 0 : 1);
        require(world.states.size() == expectedCount, "Callback created or removed another cell: " + profile.name());
        require(world.pending.isEmpty(), "Neighbour callbacks did not settle");
        for (int y = 0; y < size.height(); y++) for (int x = 0; x < size.width(); x++) {
            BlockPos pos = position(facing, x, y);
            BlockState actual = world.states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            if (pos.equals(hole)) {
                require(actual.isAir(), "Removed cell was recreated");
            } else {
                require(actual == expected(profile.block(), size, facing, x, y, hole),
                        "Wrong canonical state after callbacks: " + profile.name() + " " + size
                                + " " + facing + " cell=" + x + "," + y + " state=" + actual);
            }
        }
    }

    /** The existing pure run-partition audit covers partition arithmetic separately. */
    private static BlockState expected(Block block, Size size, Direction facing, int x, int y, BlockPos hole) {
        if (!(block instanceof AlcoveBlock)) return block.defaultBlockState();
        boolean below = present(size, facing, x, y - 1, hole);
        boolean above = present(size, facing, x, y + 1, hole);
        AlcovePart part = below ? (above ? AlcovePart.MIDDLE : AlcovePart.TOP)
                : (above ? AlcovePart.BASE : AlcovePart.SINGLE);
        int left = x, right = x;
        while (present(size, facing, left - 1, y, hole)) left--;
        while (present(size, facing, right + 1, y, hole)) right++;
        var segment = AlcoveRunPartition.segmentAt(right - left + 1, x - left, 3);
        AlcoveSpan span = switch (segment.width()) {
            case 1 -> AlcoveSpan.SINGLE;
            case 2 -> segment.index() == 0 ? AlcoveSpan.LEFT : AlcoveSpan.RIGHT;
            case 3 -> switch (segment.index()) {
                case 0 -> AlcoveSpan.TRIPLE_LEFT;
                case 1 -> AlcoveSpan.TRIPLE_CENTER;
                default -> AlcoveSpan.TRIPLE_RIGHT;
            };
            default -> throw new AssertionError("Invalid partition");
        };
        return block.defaultBlockState().setValue(FACING, facing).setValue(PART, part).setValue(SPAN, span)
                .setValue(WATERLOGGED, false);
    }

    private static boolean present(Size size, Direction facing, int x, int y, BlockPos hole) {
        return x >= 0 && x < size.width() && y >= 0 && y < size.height()
                && !position(facing, x, y).equals(hole);
    }

    private static BlockPos position(Direction facing, int x, int y) {
        Direction across = frontRightDirection(facing);
        // Exercise negative coordinates and a loaded chunk boundary without loading chunks.
        return new BlockPos(-2 + across.getStepX() * x, 64 + y, 15 + across.getStepZ() * x);
    }

    private static MemoryWorld world() throws Exception {
        MemoryWorld world = DoubleColumnRepairLaunchProbe.allocate(MemoryWorld.class);
        world.states = new HashMap<>();
        world.pending = new ArrayDeque<>();
        world.persistentStates = new DimensionDataStorage(new File("alcove-memory-only-never-saved"), null, net.minecraft.core.RegistryAccess.EMPTY);
        // Seed the actual key so getOrCreate never attempts a file read. No save method is called.
        world.persistentStates.set("erydon_cluster_manual_locks", new ClusterManualLockState());
        return world;
    }

    private static String summarize(List<Measurement> samples) {
        return "{median_us:" + median(samples.stream().mapToLong(Measurement::nanos).toArray()) / 1_000
                + ",median_reads:" + median(samples.stream().mapToLong(Measurement::reads).toArray())
                + ",median_writes:" + median(samples.stream().mapToLong(Measurement::writes).toArray())
                + ",median_neighbour_shapes:"
                + median(samples.stream().mapToLong(Measurement::neighbourShapes).toArray()) + "}";
    }

    private static long median(long[] values) {
        Arrays.sort(values);
        return values[values.length / 2];
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private record Profile(String name, Block block) { }
    private record Size(int width, int height) { }
    private record Measurement(long nanos, long reads, long writes, long neighbourShapes) { }
    private record Notification(BlockPos source, Block sourceBlock, int flags) { }

    /** Constructor bypass follows the existing headless fixtures; every used operation is overridden. */
    static final class MemoryWorld extends ServerLevel {
        Map<BlockPos, BlockState> states;
        ArrayDeque<Notification> pending;
        DimensionDataStorage persistentStates;
        long reads, writes, addedCallbacks, replacedCallbacks, neighbourShapeCallbacks, notifications;
        int mutationDepth;
        boolean draining;

        private MemoryWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }

        void resetMetrics() {
            require(pending.isEmpty() && mutationDepth == 0 && !draining, "Previous operation did not finish");
            reads = writes = addedCallbacks = replacedCallbacks = neighbourShapeCallbacks = notifications = 0;
        }

        Measurement measurement(long nanos) { return new Measurement(nanos, reads, writes, neighbourShapeCallbacks); }

        @Override public BlockState getBlockState(BlockPos pos) {
            require(++reads <= MAX_READS_PER_OPERATION, "Alcove operation exceeded bounded fixture read budget");
            return states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public DimensionDataStorage getDataStorage() { return persistentStates; }
        @Override public boolean hasChunkAt(BlockPos pos) { return true; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public int getHeight() { return 384; }
        @Override public void scheduleTick(BlockPos pos, Fluid fluid, int delay) {
            throw new AssertionError("Dry placement fixture unexpectedly scheduled fluid work");
        }

        @Override public boolean removeBlock(BlockPos pos, boolean moved) {
            return setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }

        @Override public boolean setBlock(BlockPos pos, BlockState state, int flags) {
            BlockPos immutable = pos.immutable();
            BlockState old = getBlockState(immutable);
            if (old == state) return false;
            require(++writes <= MAX_WRITES_PER_OPERATION, "Alcove callbacks failed to converge");
            if (state.isAir()) states.remove(immutable); else states.put(immutable, state);
            mutationDepth++;
            try {
                replacedCallbacks++;
                old.onRemove(this, immutable, state, false);
                if (old.getBlock() != state.getBlock()) {
                    addedCallbacks++;
                    state.onPlace(this, immutable, old, false);
                }
                pending.addLast(new Notification(immutable, old.getBlock(), flags));
            } finally {
                mutationDepth--;
            }
            if (mutationDepth == 0 && !draining) drain();
            return true;
        }

        private void drain() {
            draining = true;
            try {
                while (!pending.isEmpty()) {
                    Notification notification = pending.removeFirst();
                    for (Direction direction : DIRECTIONS) {
                        require(++notifications <= MAX_NOTIFICATIONS_PER_OPERATION,
                                "Alcove neighbour queue exceeded bounded fixture budget");
                        BlockPos target = notification.source().relative(direction);
                        BlockState before = getBlockState(target);
                        if ((notification.flags() & Block.UPDATE_NEIGHBORS) != 0) {
                            before.handleNeighborChanged(this, target, notification.sourceBlock(), notification.source(), false);
                        }
                        if ((notification.flags() & Block.UPDATE_KNOWN_SHAPE) == 0) {
                            neighbourShapeCallbacks++;
                            BlockState after = before.updateShape(direction.getOpposite(),
                                    getBlockState(notification.source()), this, target, notification.source());
                            if (after != before) setBlock(target, after, Block.UPDATE_ALL);
                        }
                    }
                }
            } finally {
                draining = false;
            }
        }
    }
}
