package com.oliver.erydon.block;

import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Arrays;

/** Builds each slope transform on its exact axis boundaries, simplifying just once. */
final class SlopeGrid extends ArrayVoxelShape {
    private SlopeGrid(BitSetDiscreteVoxelShape cells, double[] xs, double[] ys, double[] zs) {
        super(cells, xs, ys, zs);
    }

    static VoxelShape flipForTop(VoxelShape shape) {
        return transform(shape, true);
    }

    static VoxelShape rotateClockwise(VoxelShape shape, int steps) {
        for (int n = Math.floorMod(steps, 4); n > 0; n--) {
            shape = transform(shape, false);
        }
        return shape;
    }

    private static double[] points(VoxelShape shape, Axis axis, boolean reflect) {
        var positions = shape.getCoords(axis);
        if (!reflect) return positions.toDoubleArray();

        double[] reflected = new double[positions.size()];
        for (int i = 0; i < reflected.length; i++) {
            reflected[i] = 1.0 - positions.getDouble(reflected.length - 1 - i);
        }
        return reflected;
    }

    private static int index(double[] points, double boundary) {
        int i = Arrays.binarySearch(points, boundary);
        if (i < 0) throw new IllegalStateException("Missing slope boundary " + boundary);
        return i;
    }

    private static VoxelShape transform(VoxelShape shape, boolean flip) {
        // Top halves map to (x, 1-y, 1-z). A clockwise turn maps to (1-z, y, x).
        double[] xs = points(shape, flip ? Axis.X : Axis.Z, !flip);
        double[] ys = points(shape, Axis.Y, flip);
        double[] zs = points(shape, flip ? Axis.Z : Axis.X, flip);
        BitSetDiscreteVoxelShape cells = new BitSetDiscreteVoxelShape(xs.length - 1, ys.length - 1, zs.length - 1);
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            int minX = index(xs, flip ? x0 : 1.0 - z1), maxX = index(xs, flip ? x1 : 1.0 - z0);
            int minY = index(ys, flip ? 1.0 - y1 : y0), maxY = index(ys, flip ? 1.0 - y0 : y1);
            int minZ = index(zs, flip ? 1.0 - z1 : x0), maxZ = index(zs, flip ? 1.0 - z0 : x1);
            for (int x = minX; x < maxX; x++) {
                for (int y = minY; y < maxY; y++) {
                    for (int z = minZ; z < maxZ; z++) cells.fill(x, y, z);
                }
            }
        });
        return new SlopeGrid(cells, xs, ys, zs).optimize();
    }
}
