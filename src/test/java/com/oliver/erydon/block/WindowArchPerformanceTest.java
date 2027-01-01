package com.oliver.erydon.block;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WindowArchPerformanceTest {
    @Test
    void all128StatesKeepExactCollisionAndReuseCachedShapes() {
        for (var piece : WindowArchBlock.Piece.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (boolean open : new boolean[]{false, true}) {
                    VoxelShape base = WindowArchShapes.shapeFor(piece, open, false, facing);
                    // An open central pane has no frame: its sill-only shape is the authored sill.
                    VoxelShape sill = WindowArchShapes.shapeFor(WindowArchBlock.Piece.LOWER_GLASS, true, true, facing);
                    for (boolean hasSill : new boolean[]{false, true}) {
                        VoxelShape expected = hasSill ? Shapes.joinUnoptimized(base, sill, BooleanOp.OR) : base;
                        VoxelShape actual = WindowArchShapes.shapeFor(piece, open, hasSill, facing);
                        assertFalse(Shapes.joinIsNotEmpty(expected, actual, BooleanOp.NOT_SAME),
                                "Caching must preserve every occupied collision voxel");
                        assertSame(actual, WindowArchShapes.shapeFor(piece, open, hasSill, facing));
                    }
                }
            }
        }
    }

    @Test
    void breakParticlesAreBoundedForEveryStateWithoutFillingEmptyOpenings() {
        int worstOriginal = 0;
        int worstOptimized = 0;
        for (var piece : WindowArchBlock.Piece.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (boolean open : new boolean[]{false, true}) {
                    for (boolean sill : new boolean[]{false, true}) {
                        VoxelShape detailed = WindowArchShapes.shapeFor(piece, open, sill, facing);
                        VoxelShape particles = WindowArchShapes.particleShapeFor(piece, open, sill, facing);
                        assertEquals(detailed.isEmpty(), particles.isEmpty());
                        assertSame(particles, WindowArchShapes.particleShapeFor(piece, open, sill, facing));
                        if (!detailed.isEmpty()) assertEquals(detailed.bounds(), particles.bounds());
                        int count = vanillaParticleCount(particles);
                        assertTrue(count <= 64, "An arch-window break must never exceed vanilla cube debris");
                        worstOriginal = Math.max(worstOriginal, vanillaParticleCount(detailed));
                        worstOptimized = Math.max(worstOptimized, count);
                    }
                }
            }
        }
        assertTrue(worstOriginal > 1000, "The regression fixture must exercise detailed arch geometry");
        System.out.println("Arch-window breaking particles: original max=" + worstOriginal + ", optimized max=" + worstOptimized);
    }

    private static int vanillaParticleCount(VoxelShape shape) {
        int[] count = {0};
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> count[0] += divisions(x1-x0) * divisions(y1-y0) * divisions(z1-z0));
        return count[0];
    }

    private static int divisions(double extent) {
        return Math.max(2, (int)Math.ceil(Math.min(1, extent) / .25));
    }
}
