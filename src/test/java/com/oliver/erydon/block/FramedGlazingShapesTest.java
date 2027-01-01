package com.oliver.erydon.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FramedGlazingShapesTest {
    @Test
    void flatFramesKeepBothLeadAndInsetGlassInEveryOrientation() {
        for (Direction face : Direction.values()) {
            VoxelShape physical = FramedGlazingShapes.flat(FramedGlazingShapes.bit(face), false);
            assertTrue(contains(physical, orient(face, 3, 4, .5)), face.toString());
            assertFalse(contains(physical, orient(face, 3, 4, .1)), face.toString());
            assertFalse(contains(physical, orient(face, 3, 4, .9)), face.toString());
            assertTrue(contains(physical, orient(face, .5, 4, .1)), face.toString());
            assertTrue(contains(physical, orient(face, .5, 16.002, .5)), face.toString());
        }
    }

    @Test
    void joinedFacesAndTheBuildersHandleUseDifferentPhysicalAndPickingSurfaces() {
        int mask = FramedGlazingShapes.bit(Direction.NORTH) | FramedGlazingShapes.bit(Direction.EAST);
        VoxelShape physical = FramedGlazingShapes.flat(mask, false);
        VoxelShape target = FramedGlazingShapes.flat(mask, true);
        assertTrue(contains(physical, orient(Direction.NORTH, 3, 4, .5)));
        assertTrue(contains(physical, orient(Direction.EAST, 3, 4, .5)));
        assertFalse(contains(physical, orient(Direction.WEST, 3, 4, .5)));
        assertFalse(contains(physical, new Vec3(.5, .5, .5)));
        assertTrue(contains(target, new Vec3(.5, .5, .5)));
        Vec3 start = new Vec3(.5, .5, .95), end = new Vec3(.5, .5, -.1);
        assertEquals(.75 / 16, physical.clip(start, end, BlockPos.ZERO).getLocation().z, 1.e-7);
        assertEquals(10.0 / 16, target.clip(start, end, BlockPos.ZERO).getLocation().z, 1.e-7);
        assertTrue(FramedGlazingShapes.flat(0, false).isEmpty());
    }

    @Test
    void diagonalPanesHaveQuarterPixelGlassAndProjectOnlyTheLeadIntoSideCells() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            VoxelShape pane = FramedGlazingShapes.vertical(side);
            assertTrue(contains(pane, orient(side, 7.96, 8, 8.04)), side.toString());
            assertFalse(contains(pane, orient(side, 8.7, 8, 8.3)), side.toString());
            assertTrue(contains(pane, orient(side, 8.28, .6, 8.22)), side.toString());
            assertTrue(contains(pane, orient(side, 16.20, 8, .27)), side.toString());
            assertFalse(contains(pane, orient(side, 16.04, 8, -.04)), side.toString());
            assertEquals(0, pane.min(Direction.Axis.Y), 1.e-8);
            assertEquals(1, pane.max(Direction.Axis.Y), 1.e-8);
        }
    }

    private static Vec3 orient(Direction direction, double x, double y, double z) {
        Vec3 rotated = switch (direction) {
            case NORTH -> new Vec3(x, y, z);
            case EAST -> new Vec3(16 - z, y, x);
            case SOUTH -> new Vec3(16 - x, y, 16 - z);
            case WEST -> new Vec3(z, y, 16 - x);
            case UP -> new Vec3(x, 16 - z, y);
            case DOWN -> new Vec3(x, z, 16 - y);
        };
        return rotated.scale(1.0 / 16);
    }

    private static boolean contains(VoxelShape shape, Vec3 point) {
        return shape.toAabbs().stream().anyMatch(box -> box.contains(point));
    }
}
