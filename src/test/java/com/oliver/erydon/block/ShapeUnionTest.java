package com.oliver.erydon.block;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShapeUnionTest {
    @Test void preservesOrderedCollisionBoxesForSlicedAndRotatedProfiles() {
        assertTrue(ShapeUnion.of(List.of()).isEmpty());
        for (int steps : new int[]{1, 7, 32, 39}) {
            for (boolean rotated : new boolean[]{false, true}) {
                var slices = new ArrayList<VoxelShape>();
                var reference = Shapes.empty();
                for (int i = -2; i < steps + 2; i++) {
                    double low = i / 32.0, high = (i + 1) / 32.0;
                    double bottom = 0.25 + low * 0.5;
                    var slice = rotated
                            ? Shapes.box(0, bottom, 1 - high, 1, bottom + 0.225, 1 - low)
                            : Shapes.box(low, bottom, 0, high, bottom + 0.225, 1);
                    slices.add(slice);
                    reference = Shapes.or(reference, slice);
                }
                var result = ShapeUnion.of(slices);
                assertEquals(reference.toAabbs(), result.toAabbs());
                assertFalse(Shapes.joinIsNotEmpty(reference, result, BooleanOp.NOT_SAME));
            }
        }
    }
}
