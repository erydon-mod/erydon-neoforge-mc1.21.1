package com.oliver.erydon.block;

import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ArchitecturalTransformTest {
    @Test void axiomMoveRotateThenFlipKeepsArchRowsInOrder() {
        List<ArchRomanesqueBlock.Arrangement[]> rows = List.of(
                new ArchRomanesqueBlock.Arrangement[]{
                        ArchRomanesqueBlock.Arrangement.DOUBLE_TOP_L,
                        ArchRomanesqueBlock.Arrangement.DOUBLE_TOP_R},
                new ArchRomanesqueBlock.Arrangement[]{
                        ArchRomanesqueBlock.Arrangement.DOUBLE_BODY_L,
                        ArchRomanesqueBlock.Arrangement.DOUBLE_BODY_R},
                new ArchRomanesqueBlock.Arrangement[]{
                        ArchRomanesqueBlock.Arrangement.TRIPLE_TOP_L,
                        ArchRomanesqueBlock.Arrangement.TOP_LARGE,
                        ArchRomanesqueBlock.Arrangement.TRIPLE_TOP_R},
                new ArchRomanesqueBlock.Arrangement[]{
                        ArchRomanesqueBlock.Arrangement.TRIPLE_ROW2_L,
                        ArchRomanesqueBlock.Arrangement.TRIPLE_VOID,
                        ArchRomanesqueBlock.Arrangement.TRIPLE_ROW2_R},
                new ArchRomanesqueBlock.Arrangement[]{
                        ArchRomanesqueBlock.Arrangement.TRIPLE_COLUMN_UPPER_L,
                        ArchRomanesqueBlock.Arrangement.TRIPLE_VOID_COLUMN,
                        ArchRomanesqueBlock.Arrangement.TRIPLE_COLUMN_UPPER_R});
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Direction sourceRight = facing.getClockWise();
            Direction rotatedFacing = Rotation.CLOCKWISE_90.rotate(facing);
            for (Mirror mirror : new Mirror[]{Mirror.FRONT_BACK, Mirror.LEFT_RIGHT}) {
                Direction resultRight = mirror.mirror(rotatedFacing).getClockWise();
                int rotatedRightX = -sourceRight.getStepZ();
                int rotatedRightZ = sourceRight.getStepX();
                int resultRightX = mirror == Mirror.FRONT_BACK ? -rotatedRightX : rotatedRightX;
                int resultRightZ = mirror == Mirror.LEFT_RIGHT ? -rotatedRightZ : rotatedRightZ;
                int directionSign = resultRightX * resultRight.getStepX()
                        + resultRightZ * resultRight.getStepZ();
                for (var row : rows) {
                    for (int x = 0; x < row.length; x++) {
                        int expectedColumn = directionSign < 0 ? row.length - 1 - x : x;
                        assertEquals(row[expectedColumn], row[x].mirrored(),
                                facing + " " + mirror + " " + row[x]);
                    }
                }
            }
        }
    }

    @Test void windowMirrorsReverseLocalHandednessForBothWorldAxes() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (Mirror mirror : new Mirror[]{Mirror.FRONT_BACK, Mirror.LEFT_RIGHT}) {
                Direction mirroredFacing = mirror.mirror(facing);
                assertEquals(mirroredFacing.getClockWise(), mirror.mirror(facing.getCounterClockWise()));
                for (var piece : WindowArchBlock.Piece.values()) {
                    var result = piece.mirrored();
                    assertEquals(piece, result.mirrored());
                    if (piece.name().endsWith("LEFT")) assertTrue(result.name().endsWith("RIGHT"));
                    if (piece.name().endsWith("RIGHT")) assertTrue(result.name().endsWith("LEFT"));
                }
            }
        }
    }

    @Test void archMirrorsKeepClusterLayoutAndQuarterTurnsPreserveLocalSides() {
        for (var arrangement : ArchRomanesqueBlock.Arrangement.values()) {
            var mirrored = arrangement.mirrored();
            assertEquals(arrangement, mirrored.mirrored());
            assertEquals(arrangement.sideL(), mirrored.sideR());
            assertEquals(arrangement.sideR(), mirrored.sideL());
            assertEquals(arrangement.upperL(), mirrored.upperR());
            assertEquals(arrangement.columnL(), mirrored.columnR());
            assertEquals(arrangement.plinthL(), mirrored.plinthR());
            assertEquals(arrangement.corner(), mirrored.corner());
            assertEquals(arrangement.hasTopLarge(), mirrored.hasTopLarge());
            assertEquals(arrangement.isVoid(), mirrored.isVoid());
        }
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (Rotation rotation : Rotation.values()) {
                assertEquals(rotation.rotate(facing).getCounterClockWise(),
                        rotation.rotate(facing.getCounterClockWise()));
            }
        }
    }

    @Test void entryPointsUseTheAuditedMappingsWithoutTouchingGlassOrOpenState() throws Exception {
        String window = Files.readString(Path.of("src/main/java/com/oliver/erydon/block/WindowArchBlock.java"));
        String body = window.substring(window.indexOf("public BlockState mirror("), window.indexOf("private void applyRectLayout"));
        assertTrue(body.contains("mirror != Mirror.NONE"));
        assertTrue(body.contains("piece = piece.mirrored()"));
        assertFalse(body.contains(".setValue(GLASS"));
        assertFalse(body.contains(".setValue(OPEN"));
    }

    @Test void multifacePlacementUsesTheClickedAxisEvenAtCorners() {
        for (Direction direction : Direction.values()) {
            double boundary = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0 : 1;
            assertEquals(direction.getOpposite(), MultifacePlacement.touchingFace(direction, boundary, boundary, boundary));
            assertNull(MultifacePlacement.touchingFace(direction, .5, .5, .5));
        }
    }
}
