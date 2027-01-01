package com.oliver.erydon.block;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** Builds one exact coordinate grid instead of repeatedly merging authored slices. */
final class AlcoveVoxelShapes {
    private AlcoveVoxelShapes() { }

    static VoxelShape fromBoxes(List<double[]> boxes) {
        return fromBoxes(boxes, false);
    }

    static VoxelShape fromBoxes(List<double[]> boxes, boolean cacheOutline) {
        if (boxes.isEmpty()) return Shapes.empty();
        double[][] coordinates = new double[3][];
        for (int axis = 0; axis < 3; axis++) {
            TreeSet<Double> values = new TreeSet<>();
            for (double[] box : boxes) {
                values.add(box[axis]);
                values.add(box[axis + 3]);
            }
            coordinates[axis] = values.stream().mapToDouble(Double::doubleValue).toArray();
        }
        BitSetDiscreteVoxelShape cells = new BitSetDiscreteVoxelShape(coordinates[0].length - 1,
                coordinates[1].length - 1, coordinates[2].length - 1);
        for (double[] box : boxes) {
            int[] first = new int[3], last = new int[3];
            for (int axis = 0; axis < 3; axis++) {
                first[axis] = Arrays.binarySearch(coordinates[axis], box[axis]);
                last[axis] = Arrays.binarySearch(coordinates[axis], box[axis + 3]);
            }
            for (int x = first[0]; x < last[0]; x++) {
                for (int y = first[1]; y < last[1]; y++) {
                    for (int z = first[2]; z < last[2]; z++) cells.fill(x, y, z);
                }
            }
        }
        return cacheOutline
                ? new CachedOutlineShape(cells, coordinates[0], coordinates[1], coordinates[2])
                : new AuthoredShape(cells, coordinates[0], coordinates[1], coordinates[2]);
    }

    static VoxelShape fromGrid(DiscreteVoxelShape cells, double[] x, double[] y, double[] z) {
        return new CachedOutlineShape(cells, x, y, z);
    }

    private static class AuthoredShape extends ArrayVoxelShape {
        private final List<AABB> boxes;

        private AuthoredShape(DiscreteVoxelShape cells, double[] x, double[] y, double[] z) {
            super(cells, x, y, z);
            boxes = List.copyOf(super.toAabbs());
        }

        @Override public List<AABB> toAabbs() {
            return boxes;
        }
    }

    // Cache the exact vanilla edge sequence lazily. Collision and raycasts still use
    // the original grid and boxes, and an untargeted shape keeps no edge buffer.
    private static final class CachedOutlineShape extends AuthoredShape {
        private volatile double[] outline;

        private CachedOutlineShape(DiscreteVoxelShape cells, double[] x, double[] y, double[] z) {
            super(cells, x, y, z);
        }

        @Override public void forAllEdges(Shapes.DoubleLineConsumer consumer) {
            double[] edges = outline;
            if (edges == null) edges = prepareOutline();
            for (int i = 0; i < edges.length; i += 6) {
                consumer.consume(edges[i], edges[i + 1], edges[i + 2], edges[i + 3], edges[i + 4], edges[i + 5]);
            }
        }

        private synchronized double[] prepareOutline() {
            if (outline == null) {
                var edges = new DoubleArrayList();
                super.forAllEdges((x0, y0, z0, x1, y1, z1) -> {
                    edges.add(x0);
                    edges.add(y0);
                    edges.add(z0);
                    edges.add(x1);
                    edges.add(y1);
                    edges.add(z1);
                });
                outline = edges.toDoubleArray();
            }
            return outline;
        }
    }
}
