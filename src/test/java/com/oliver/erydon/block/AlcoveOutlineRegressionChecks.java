package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.EmptyBlockGetter;

import java.util.Arrays;

import static com.oliver.erydon.block.AlcoveBlock.*;

/** Replays the shape operations Minecraft uses when the crosshair hits a block. */
final class AlcoveOutlineRegressionChecks {
    private static final String TIMINGS = "erydon.alcove_test.outline_timings";
    private static volatile long consumed;

    private AlcoveOutlineRegressionChecks() { }

    static void run() {
        if (!Boolean.getBoolean(TIMINGS)) return;
        measure("plain", Blocks.STONE.defaultBlockState());
        for (GeometryProfile profile : GeometryProfile.values()) {
            var block = new AlcoveBlock(BlockBehaviour.Properties.of(), 3, profile);
            measure(profile.name(), block.defaultBlockState().setValue(FACING, Direction.SOUTH));
            // Print one ordered geometry/outline fingerprint for all the states with distinct shapes.
            var fingerprint = new Fingerprint();
            for (AlcovePart part : AlcovePart.values()) {
                for (AlcoveSpan span : AlcoveSpan.values()) {
                    for (Direction facing : Direction.Plane.HORIZONTAL) {
                        VoxelShape outline = outline(block.defaultBlockState().setValue(PART, part).setValue(SPAN, span).setValue(FACING, facing));
                        outline.forAllEdges(fingerprint);
                        for (var box : outline.toAabbs()) {
                            fingerprint.consume(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                        }
                    }
                }
            }
            System.out.printf("ALCOVE_SHAPE %s entries=%d hash=%016x%n", profile, fingerprint.count, fingerprint.hash);
        }
    }

    private static void measure(String style, BlockState state) {
        VoxelShape shape = outline(state);
        var fingerprint = new Fingerprint();
        long start = System.nanoTime();
        shape.forAllEdges(fingerprint);
        long firstEdgeNanos = System.nanoTime() - start;
        var from = new Vec3(.5, .94, 2.0);
        var to = new Vec3(.5, .94, -.5);
        for (int i = 0; i < 24; i++) {
            shape.forAllEdges(fingerprint);
            shape.clip(from, to, BlockPos.ZERO);
        }
        long[] edgeTimes = new long[31];
        long[] rayTimes = new long[31];
        for (int i = 0; i < edgeTimes.length; i++) {
            start = System.nanoTime();
            shape.forAllEdges(fingerprint);
            edgeTimes[i] = System.nanoTime() - start;
            start = System.nanoTime();
            for (int ray = 0; ray < 100; ray++) {
                var hit = shape.clip(from, to, BlockPos.ZERO);
                if (hit != null) fingerprint.add(hit.getLocation().z);
            }
            rayTimes[i] = (System.nanoTime() - start) / 100;
        }
        consumed = fingerprint.hash;
        Arrays.sort(edgeTimes);
        Arrays.sort(rayTimes);
        System.out.printf(java.util.Locale.ROOT,
                "ALCOVE_AIM %s firstOutlineUs=%.2f medianOutlineUs=%.2f p95OutlineUs=%.2f medianRayUs=%.2f%n",
                style, firstEdgeNanos / 1_000.0, edgeTimes[15] / 1_000.0, edgeTimes[29] / 1_000.0, rayTimes[15] / 1_000.0);
    }

    private static VoxelShape outline(BlockState state) {
        return state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
    }

    private static final class Fingerprint implements Shapes.DoubleLineConsumer {
        private int count;
        private long hash = 1;

        @Override public void consume(double x0, double y0, double z0, double x1, double y1, double z1) {
            count++;
            add(x0);
            add(y0);
            add(z0);
            add(x1);
            add(y1);
            add(z1);
        }

        private void add(double coordinate) {
            hash = 31 * hash + Double.doubleToLongBits(coordinate);
        }
    }
}
