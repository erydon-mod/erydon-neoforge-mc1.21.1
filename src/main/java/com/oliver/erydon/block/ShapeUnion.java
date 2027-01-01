package com.oliver.erydon.block;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.List;

/** Join the authored slices before simplifying, so each face is traversed only once. */
final class ShapeUnion {
    private ShapeUnion() {}

    static VoxelShape of(List<VoxelShape> slices) {
        if (slices.isEmpty()) return Shapes.empty();
        return join(slices, 0, slices.size()).optimize();
    }

    private static VoxelShape join(List<VoxelShape> slices, int from, int to) {
        if (to - from == 1) return slices.get(from);
        int mid = (from + to) >>> 1;
        return Shapes.joinUnoptimized(join(slices, from, mid), join(slices, mid, to), BooleanOp.OR);
    }
}
