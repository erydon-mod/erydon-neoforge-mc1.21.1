package com.oliver.erydon.block;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.EmptyBlockGetter;

import java.lang.reflect.Method;

import static com.oliver.erydon.block.AlcoveBlock.*;

/** Regression for Axiom's Move Builder Tool: verify placed states and whole-cluster geometry. */
public final class AlcoveTransformLaunchProbe implements PreLaunchEntrypoint {
    private int cases;
    private Method axiomRotate;
    private Method axiomFlip;
    private Method axiomAdd;
    private Method axiomGet;
    private Class<?> regionClass;

    @Override public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            AlcoveOutlineRegressionChecks.run();
            AlcoveUpdateRegressionChecks.run();
            if (Boolean.getBoolean("erydon.alcove_test.axiom")) {
                regionClass = Class.forName("com.moulberry.axiom.render.regions.ChunkedBlockRegion");
                axiomRotate = regionClass.getMethod("rotate", Direction.Axis.class, int.class);
                axiomFlip = regionClass.getMethod("flip", Direction.Axis.class);
                axiomAdd = regionClass.getMethod("addBlock", int.class, int.class, int.class, BlockState.class);
                axiomGet = regionClass.getMethod("getBlockStateOrNull", int.class, int.class, int.class);
            }
            for (GeometryProfile profile : GeometryProfile.values()) {
                AlcoveBlock block = new AlcoveBlock(BlockBehaviour.Properties.of(), 3, profile);
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    for (int width = 1; width <= 3; width++) {
                        for (AlcovePart part : AlcovePart.values()) {
                            for (boolean waterlogged : new boolean[]{false, true}) {
                                for (Mirror mirror : Mirror.values()) {
                                    for (Rotation rotation : Rotation.values()) {
                                        verify(block, facing, width, part, waterlogged, mirror, rotation, false);
                                        verify(block, facing, width, part, waterlogged, mirror, rotation, true);
                                    }
                                }
                            }
                        }
                    }
                }
            }
            System.out.println("ERYDON_ALCOVE_TRANSFORMS_OK: " + cases
                    + " clusters; all three styles, widths 1/2/3, both operation orders, all facings, parts and water states; "
                    + (regionClass == null ? "Minecraft state entry points" : "actual Axiom region transformations"));
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private void verify(AlcoveBlock block, Direction facing, int width, AlcovePart part,
                        boolean waterlogged, Mirror mirror, Rotation rotation,
                        boolean rotateFirst) throws Exception {
        Direction across = facing.getCounterClockWise();
        Direction movedAcross = transform(across, mirror, rotation, rotateFirst);
        Direction movedFacing = transform(facing, mirror, rotation, rotateFirst);
        Direction newAcross = movedFacing.getCounterClockWise();
        boolean reversed = movedAcross != newAcross;
        BlockState[] source = new BlockState[width];
        AABB sourceBounds = null;
        Object region = regionClass == null ? null : regionClass.getConstructor().newInstance();
        for (int x = 0; x < width; x++) {
            source[x] = block.defaultBlockState().setValue(FACING, facing).setValue(SPAN, span(width, x))
                    .setValue(PART, part).setValue(WATERLOGGED, waterlogged);
            AABB sourceBox = bounds(source[x]).move(x * across.getStepX(), 0, x * across.getStepZ());
            sourceBounds = sourceBounds == null ? sourceBox : sourceBounds.minmax(sourceBox);
            if (region != null) axiomAdd.invoke(region, x * across.getStepX(), 0,
                    x * across.getStepZ(), source[x]);
        }
        if (region != null) {
            region = rotateFirst ? flipRegion(rotateRegion(region, rotation), mirror)
                    : rotateRegion(flipRegion(region, mirror), rotation);
        }
        AABB actualBounds = null;
        for (int x = 0; x < width; x++) {
            BlockState actual = region == null
                    ? (rotateFirst ? source[x].rotate(rotation).mirror(mirror) : source[x].mirror(mirror).rotate(rotation))
                    : (BlockState) axiomGet.invoke(region, x * movedAcross.getStepX(), 0, x * movedAcross.getStepZ());
            BlockState expected = source[x].setValue(FACING, movedFacing)
                    .setValue(SPAN, span(width, reversed ? width - 1 - x : x));
            String context = "width=" + width + " facing=" + facing + " part=" + part + " col=" + x
                    + " " + mirror + " " + rotation + " rotateFirst=" + rotateFirst;
            require(actual != null, "Missing transformed block: " + context);
            // Use the actual shape too: the old mapping extends both sides outwards by whole blocks.
            AABB actualBox = bounds(actual).move(x * movedAcross.getStepX(), 0, x * movedAcross.getStepZ());
            actualBounds = actualBounds == null ? actualBox : actualBounds.minmax(actualBox);
            require(actual.getValue(FACING) == movedFacing && actual.getValue(SPAN) == expected.getValue(SPAN),
                    "Wrong alcove half: " + context + " expected " + expected.getValue(SPAN) + " got " + actual.getValue(SPAN));
            require(actual.getValue(PART) == part && actual.getValue(WATERLOGGED) == waterlogged,
                    "Transform changed the row or water state: " + context);
            require(actual.getBlock() == block, "Transform changed material/style: " + context);
            require(source[x].mirror(mirror).mirror(mirror) == source[x], "Double flip did not restore state");
            require(source[x].rotate(Rotation.CLOCKWISE_90).rotate(Rotation.CLOCKWISE_90)
                    .rotate(Rotation.CLOCKWISE_90).rotate(Rotation.CLOCKWISE_90) == source[x],
                    "Four quarter-turns did not restore state");
        }
        AABB correctBounds = transformBounds(sourceBounds, mirror, rotation, rotateFirst);
        // Opposite authored Modern crown halves differ by 0.0000026 model units.
        double tolerance = 0.0000002;
        require(Math.abs(actualBounds.minX - correctBounds.minX) < tolerance
                        && Math.abs(actualBounds.minY - correctBounds.minY) < tolerance
                        && Math.abs(actualBounds.minZ - correctBounds.minZ) < tolerance
                        && Math.abs(actualBounds.maxX - correctBounds.maxX) < tolerance
                        && Math.abs(actualBounds.maxY - correctBounds.maxY) < tolerance
                        && Math.abs(actualBounds.maxZ - correctBounds.maxZ) < tolerance,
                "Transformed cluster extends beyond its intended width: "
                + actualBounds + " != " + correctBounds);
        cases++;
    }

    private Object flipRegion(Object region, Mirror mirror) throws Exception {
        return mirror == Mirror.NONE ? region : axiomFlip.invoke(region,
                mirror == Mirror.FRONT_BACK ? Direction.Axis.X : Direction.Axis.Z);
    }

    private Object rotateRegion(Object region, Rotation rotation) throws Exception {
        int turns = switch (rotation) {
            case NONE -> 0;
            case CLOCKWISE_90 -> -1;
            case CLOCKWISE_180 -> 2;
            case COUNTERCLOCKWISE_90 -> 1;
        };
        return axiomRotate.invoke(region, Direction.Axis.Y, turns);
    }

    private static Direction transform(Direction direction, Mirror mirror, Rotation rotation, boolean rotateFirst) {
        return rotateFirst ? mirror.mirror(rotation.rotate(direction)) : rotation.rotate(mirror.mirror(direction));
    }

    private static AlcoveSpan span(int width, int column) {
        if (width == 1) return AlcoveSpan.SINGLE;
        if (width == 2) return column == 0 ? AlcoveSpan.LEFT : AlcoveSpan.RIGHT;
        return switch (column) {
            case 0 -> AlcoveSpan.TRIPLE_LEFT;
            case 1 -> AlcoveSpan.TRIPLE_CENTER;
            default -> AlcoveSpan.TRIPLE_RIGHT;
        };
    }

    private static AABB bounds(BlockState state) {
        return ((com.oliver.erydon.mixin.AuthoredCollisionAccessor) state.getBlock()).erydon$authoredCollision(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()).bounds();
    }

    private static AABB transformBounds(AABB bounds, Mirror mirror, Rotation rotation, boolean rotateFirst) {
        double minX = Double.POSITIVE_INFINITY, minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY, maxZ = maxX;
        for (double x : new double[]{bounds.minX, bounds.maxX}) {
            for (double z : new double[]{bounds.minZ, bounds.maxZ}) {
                Vec3 point = new Vec3(x - 0.5, 0, z - 0.5);
                point = rotateFirst ? mirror(rotate(point, rotation), mirror) : rotate(mirror(point, mirror), rotation);
                minX = Math.min(minX, point.x + 0.5); maxX = Math.max(maxX, point.x + 0.5);
                minZ = Math.min(minZ, point.z + 0.5); maxZ = Math.max(maxZ, point.z + 0.5);
            }
        }
        return new AABB(minX, bounds.minY, minZ, maxX, bounds.maxY, maxZ);
    }

    private static Vec3 mirror(Vec3 point, Mirror mirror) {
        return new Vec3(mirror == Mirror.FRONT_BACK ? -point.x : point.x, point.y,
                mirror == Mirror.LEFT_RIGHT ? -point.z : point.z);
    }

    private static Vec3 rotate(Vec3 point, Rotation rotation) {
        return switch (rotation) {
            case NONE -> point;
            case CLOCKWISE_90 -> new Vec3(-point.z, point.y, point.x);
            case CLOCKWISE_180 -> new Vec3(-point.x, point.y, -point.z);
            case COUNTERCLOCKWISE_90 -> new Vec3(point.z, point.y, -point.x);
        };
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
