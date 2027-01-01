package com.oliver.erydon.block;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.oliver.erydon.block.GlazingShallowSlopeBlock.*;

/** Production placement and targeting against the authored glass meshes, under Fabric bootstrap. */
final class GlazingShallowSlopeLaunchChecks {
    static void run() throws Exception {
        TestWorld world = DoubleColumnRepairLaunchProbe.allocate(TestWorld.class);
        world.states = new HashMap<>();
        int placements = 0, states = 0, samples = 0;
        for (String finish : List.of("tinted", "silver", "crystal", "bronze")) {
            for (Variant variant : Variant.values()) {
                GlazingShallowSlopeBlock block = new GlazingShallowSlopeBlock(
                        net.minecraft.world.level.block.state.BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS), variant);
                Half fixedHalf = variant == Variant.UPPER ? Half.TOP : Half.BOTTOM;
                require(block.defaultBlockState().getValue(HALF) == fixedHalf, "Incorrect default section");
                String id = "glazing_framed_" + finish + "_shallow_slope_" + variant.name().toLowerCase(java.util.Locale.ROOT);
                JsonObject variants = resource("blockstates/" + id + ".json").getAsJsonObject("variants");
                // Ceiling, floor and side clicks at either height must all retain the held section.
                for (Direction facing : Direction.Plane.HORIZONTAL) for (Direction side : Direction.values()) {
                    for (double hitY : new double[]{.1, .5, .9}) for (boolean water : new boolean[]{false, true}) {
                        world.water = water;
                        world.states.clear();
                        world.states.put(BlockPos.ZERO.below(), block.defaultBlockState());
                        var context = new DirectionalPlaceContext(world, BlockPos.ZERO, facing, ItemStack.EMPTY, side) {
                            @Override public Vec3 getClickLocation() { return new Vec3(.5, hitY, .5); }
                        };
                        BlockState placed = block.getStateForPlacement(context);
                        require(placed.getValue(HALF) == fixedHalf, "Click changed held section: " + id + " " + side + " " + hitY);
                        require(placed.getValue(FACING) == facing, "Placement does not follow shallow-stair facing");
                        require(placed.getValue(WATERLOGGED) == water, "Placement lost waterlogging");
                        require(placed.getValue(SHAPE) == SlopeShape.STRAIGHT, "Vertical stack created a corner");
                        placements++;
                    }
                }
                world.water = false;
                world.states.clear();
                for (Direction facing : Direction.Plane.HORIZONTAL) for (SlopeShape shape : SlopeShape.values()) {
                    VoxelShape fixed = block.getShape(block.defaultBlockState().setValue(FACING, facing).setValue(SHAPE, shape),
                            world, BlockPos.ZERO, null);
                    for (Half half : Half.values()) for (boolean water : new boolean[]{false, true}) {
                        BlockState state = block.defaultBlockState().setValue(FACING, facing).setValue(SHAPE, shape)
                                .setValue(HALF, half).setValue(WATERLOGGED, water);
                        require(state.getShape(world, BlockPos.ZERO, null) == fixed,
                                "Saved half changed targeting: " + id + " " + state);
                        require(block.getCollisionShape(state, world, BlockPos.ZERO, null) == fixed,
                                "Collision and targeting diverged");
                        require((block.getFluidState(state).getType() == Fluids.WATER) == water, "Saved waterlogging changed");
                        String key = "half=" + half.getSerializedName() + ",shape=" + shape.getSerializedName() + ",facing=" + facing.getSerializedName()
                                + ",waterlogged=" + water;
                        JsonObject render = variants.getAsJsonObject(key);
                        require(render != null && !render.has("x"), "Render still inverts the section: " + id + " " + key);
                        samples += shape == SlopeShape.STRAIGHT ? checkMesh(fixed, render, id + " " + key)
                                : checkSmoothCorner(fixed, variant, facing, shape, half, id + " " + key);
                        for (Rotation rotation : Rotation.values()) {
                            require(state.rotate(rotation).getValue(FACING) == rotation.rotate(facing), "Rotation changed facing");
                        }
                        states++;
                    }
                }
                corners(block, world);
            }
        }
        System.out.println("ERYDON_SHALLOW_GLAZING_OK: placementCases=" + placements + " savedStates=" + states
                + " meshSamples=" + samples + " finishes=4");
        com.oliver.erydon.client.model.GlazingSlopeReviewLaunchProbe.runChecks();
    }

    private static void corners(GlazingShallowSlopeBlock block, TestWorld world) {
        GlazingShallowSlopeBlock opposite = new GlazingShallowSlopeBlock(
                net.minecraft.world.level.block.state.BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS),
                block.defaultBlockState().getValue(HALF) == Half.TOP ? Variant.LOWER : Variant.UPPER);
        for (Direction facing : Direction.Plane.HORIZONTAL) for (Half half : Half.values()) {
            for (Half neighborHalf : Half.values()) for (boolean left : new boolean[]{false, true}) {
                Direction turn = left ? facing.getCounterClockWise() : facing.getClockWise();
                BlockState self = block.defaultBlockState().setValue(FACING, facing).setValue(HALF, half);
                BlockState other = block.defaultBlockState().setValue(FACING, turn).setValue(HALF, neighborHalf);
                for (boolean front : new boolean[]{false, true}) {
                    Direction side = front ? facing : facing.getOpposite();
                    BlockPos pos = BlockPos.ZERO.relative(side);
                    world.states.clear();
                    world.states.put(pos, other);
                    BlockState updated = block.updateShape(self, side, other, world, BlockPos.ZERO, pos);
                    SlopeShape expected = front ? (left ? SlopeShape.INNER_LEFT : SlopeShape.INNER_RIGHT)
                            : (left ? SlopeShape.OUTER_LEFT : SlopeShape.OUTER_RIGHT);
                    require(updated.getValue(SHAPE) == expected, "Saved half prevents automatic corner");
                    world.states.put(pos, opposite.defaultBlockState().setValue(FACING, turn));
                    updated = block.updateShape(self, side, world.getBlockState(pos), world, BlockPos.ZERO, pos);
                    require(updated.getValue(SHAPE) == SlopeShape.STRAIGHT, "Lower and upper formed an incompatible corner");
                    world.states.clear();
                    updated = block.updateShape(updated.setValue(SHAPE, expected), side,
                            Blocks.AIR.defaultBlockState(), world, BlockPos.ZERO, pos);
                    require(updated.getValue(SHAPE) == SlopeShape.STRAIGHT, "Removing neighbor did not restore straight glass");
                }
            }
        }
    }

    private static int checkMesh(VoxelShape shape, JsonObject render, String label) {
        String path = render.get("model").getAsString().substring("erydon:".length());
        JsonObject model = resource("models/" + path + ".json");
        while (!model.has("elements")) {
            model = resource("models/" + model.get("parent").getAsString().substring("erydon:".length()) + ".json");
        }
        List<double[][]> triangles = new ArrayList<>();
        double yaw = Math.toRadians(render.get("y").getAsDouble());
        for (var value : model.getAsJsonArray("elements")) {
            JsonObject element = value.getAsJsonObject();
            double[][] vertices = new double[8][3];
            for (int index = 0; index < 8; index++) {
                double[] p = vertices[index];
                for (int axis = 0; axis < 3; axis++) {
                    p[axis] = element.getAsJsonArray((index & (1 << axis)) == 0 ? "from" : "to").get(axis).getAsDouble() / 16;
                }
                if (element.has("rotation")) {
                    JsonObject rotation = element.getAsJsonObject("rotation");
                    JsonArray origin = rotation.getAsJsonArray("origin");
                    int axis = "xyz".indexOf(rotation.get("axis").getAsString()), b = (axis + 1) % 3, c = (axis + 2) % 3;
                    double angle = Math.toRadians(rotation.get("angle").getAsDouble());
                    double u = p[b] - origin.get(b).getAsDouble() / 16, v = p[c] - origin.get(c).getAsDouble() / 16;
                    p[b] = origin.get(b).getAsDouble() / 16 + u * Math.cos(angle) - v * Math.sin(angle);
                    p[c] = origin.get(c).getAsDouble() / 16 + u * Math.sin(angle) + v * Math.cos(angle);
                }
                double x = p[0] - .5, z = p[2] - .5;
                p[0] = .5 + x * Math.cos(yaw) - z * Math.sin(yaw);
                p[2] = .5 + x * Math.sin(yaw) + z * Math.cos(yaw);
            }
            for (String face : element.getAsJsonObject("faces").keySet()) {
                int[] indices = switch (face) {
                    case "up" -> new int[]{2, 3, 7, 6}; case "down" -> new int[]{0, 4, 5, 1};
                    case "north" -> new int[]{0, 1, 3, 2}; case "south" -> new int[]{4, 6, 7, 5};
                    case "west" -> new int[]{0, 2, 6, 4}; case "east" -> new int[]{1, 5, 7, 3};
                    default -> throw new AssertionError(face);
                };
                triangles.add(new double[][]{vertices[indices[0]], vertices[indices[1]], vertices[indices[2]]});
                triangles.add(new double[][]{vertices[indices[0]], vertices[indices[2]], vertices[indices[3]]});
            }
        }
        return checkTriangles(shape, triangles, label);
    }

    private static int checkSmoothCorner(VoxelShape shape, Variant variant, Direction facing, SlopeShape corner,
                                         Half half, String label) {
        var profile = variant == Variant.UPPER ? GlazingSlopeGeometry.Profile.SHALLOW_UPPER
                : GlazingSlopeGeometry.Profile.SHALLOW_LOWER;
        List<double[][]> triangles = new ArrayList<>();
        for (var face : GlazingSlopeGeometry.faces(profile, facing, corner.getSerializedName(), half)) {
            for (int i = 1; i < face.vertices().size() - 1; i++) {
                var a = face.vertices().get(0); var b = face.vertices().get(i); var c = face.vertices().get(i + 1);
                triangles.add(new double[][]{{a.x(), a.y(), a.z()}, {b.x(), b.y(), b.z()}, {c.x(), c.y(), c.z()}});
            }
        }
        return checkTriangles(shape, triangles, label);
    }

    private static int checkTriangles(VoxelShape shape, List<double[][]> triangles, String label) {
        int samples = 0;
        for (int ix = 0; ix < 32; ix++) for (int iz = 0; iz < 32; iz++) {
            double x = (ix + .5) / 32, z = (iz + .5) / 32;
            double bottom = Double.POSITIVE_INFINITY, top = Double.NEGATIVE_INFINITY;
            for (double[][] triangle : triangles) {
                double[] a = triangle[0], b = triangle[1], c = triangle[2];
                double denominator = (b[2] - c[2]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[2] - c[2]);
                if (Math.abs(denominator) < 1e-10) continue;
                double u = ((b[2] - c[2]) * (x - c[0]) + (c[0] - b[0]) * (z - c[2])) / denominator;
                double v = ((c[2] - a[2]) * (x - c[0]) + (a[0] - c[0]) * (z - c[2])) / denominator;
                if (u < -1e-8 || v < -1e-8 || u + v > 1 + 1e-8) continue;
                double y = u * a[1] + v * b[1] + (1 - u - v) * c[1];
                bottom = Math.min(bottom, y); top = Math.max(top, y);
            }
            if (!Double.isFinite(bottom)) continue;
            var hit = shape.clip(new Vec3(x, 2, z), new Vec3(x, -1, z), BlockPos.ZERO);
            var underside = shape.clip(new Vec3(x, -1, z), new Vec3(x, 2, z), BlockPos.ZERO);
            // Existing authored voxel stair-steps approximate smooth glass/frame edges to about one model pixel.
            require(hit != null && underside != null && Math.abs(hit.getLocation().y - top) < .065
                    && Math.abs(underside.getLocation().y - bottom) < .065,
                    "Selection misses visible glass: " + label + " at " + x + "," + z);
            samples++;
        }
        return samples;
    }

    private static JsonObject resource(String path) {
        var stream = GlazingShallowSlopeLaunchChecks.class.getResourceAsStream("/assets/erydon/" + path);
        require(stream != null, "Missing model resource: " + path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (java.io.IOException failure) { throw new AssertionError(failure); }
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    /** Constructor bypass stays in the test; only these in-memory world operations are called. */
    static final class TestWorld extends ServerLevel {
        Map<BlockPos, BlockState> states;
        boolean water;
        private TestWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos pos) { return water ? Fluids.WATER.getSource(false) : Fluids.EMPTY.defaultFluidState(); }
        @Override public void scheduleTick(BlockPos pos, Fluid fluid, int delay) {}
    }
}
