package com.oliver.erydon.block;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SlopeGridTest {
    @Test
    void bothHalvesAndAllFacingsKeepTheOriginalBoxOrderAndOccupancy() {
        // Steep profiles have authored boundaries between grid steps and just outside the cell.
        VoxelShape base = Shapes.or(
                Shapes.box(.000625, 0, -.000625, 1.000625, .0625, .999375),
                Shapes.box(.03125, .0625, .125, .71875, .625, .999375),
                Shapes.box(.0625, .625, .25, .5, .9375, .75));
        for (boolean top : new boolean[]{false, true}) {
            VoxelShape source = top ? SlopeGrid.flipForTop(base) : base;
            VoxelShape expected = top ? transformBoxes(base, true) : base;
            for (int turns = 0; turns < 4; turns++) {
                VoxelShape actual = SlopeGrid.rotateClockwise(source, turns);
                assertEquals(expected.toAabbs(), actual.toAabbs());
                assertFalse(Shapes.joinIsNotEmpty(expected, actual, BooleanOp.NOT_SAME));
                expected = transformBoxes(expected, false);
            }
        }
    }

    private static VoxelShape transformBoxes(VoxelShape shape, boolean flip) {
        VoxelShape result = Shapes.empty();
        for (var box : shape.toAabbs()) {
            VoxelShape transformed = flip
                    ? Shapes.box(box.minX, 1 - box.maxY, 1 - box.maxZ, box.maxX, 1 - box.minY, 1 - box.minZ)
                    : Shapes.box(1 - box.maxZ, box.minY, box.minX, 1 - box.minZ, box.maxY, box.maxX);
            result = Shapes.or(result, transformed);
        }
        return result;
    }
}
