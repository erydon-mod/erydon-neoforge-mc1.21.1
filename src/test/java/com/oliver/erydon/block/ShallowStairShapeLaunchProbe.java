package com.oliver.erydon.block;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Compares independently built and shared stair voxels under Fabric's Minecraft runtime. */
public final class ShallowStairShapeLaunchProbe implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            GlazingShallowSlopeLaunchChecks.run();
            verifySpiralCollisionShapes();
            SpiralStairCollisionLaunchChecks.run();
            SpiralStairMovementLaunchChecks.run();
            List<ShallowStairsBlockBase> blocks = List.of(
                    bottom(Blocks.STONE), top(Blocks.STONE),
                    bottom(Blocks.OAK_PLANKS), top(Blocks.OAK_PLANKS),
                    bottom(Blocks.GLASS), top(Blocks.GLASS));
            var executor = Executors.newFixedThreadPool(12);
            try {
                BlockState concurrentState = blocks.get(0).defaultBlockState()
                        .setValue(StairBlock.SHAPE, StairsShape.INNER_RIGHT).setValue(StairBlock.FACING, Direction.EAST);
                var calls = new java.util.ArrayList<java.util.concurrent.Callable<VoxelShape>>();
                for (int i = 0; i < 120; i++) {
                    calls.add(() -> blocks.get(0).getShape(concurrentState, null, BlockPos.ZERO, null));
                }
                var results = executor.invokeAll(calls);
                VoxelShape first = results.get(0).get(20, TimeUnit.SECONDS);
                for (var result : results) {
                    if (result.get(20, TimeUnit.SECONDS) != first) {
                        throw new AssertionError("Concurrent first calls did not publish one shape");
                    }
                }
            } finally {
                executor.shutdownNow();
            }
            LowerShallowStairLaunchChecks.run();
            Map<Integer, VoxelShape> slots = new HashMap<>();
            int cases = 0;
            for (ShallowStairsBlockBase block : blocks) {
                if (block.getClass() != ShallowStairsTopBlock.class
                        && block.getClass() != ShallowStairsBottomBlock.class) {
                    throw new AssertionError("Unreviewed shallow-stair subclass: " + block.getClass());
                }
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    for (StairsShape shape : StairsShape.values()) {
                        boolean upper = block instanceof ShallowStairsTopBlock;
                        VoxelShape expected = ShallowStairShapes.create(upper, facing, shape);
                        for (Half half : Half.values()) {
                            for (boolean waterlogged : new boolean[]{false, true}) {
                                BlockState state = block.defaultBlockState()
                                        .setValue(StairBlock.FACING, facing)
                                        .setValue(StairBlock.SHAPE, shape)
                                        .setValue(StairBlock.HALF, half)
                                        .setValue(ShallowStairsBlockBase.WATERLOGGED, waterlogged);
                                VoxelShape actual = state.getShape(null, BlockPos.ZERO, null);
                                if (Shapes.joinIsNotEmpty(expected, actual, BooleanOp.NOT_SAME)
                                        || actual != block.getCollisionShape(state, null, BlockPos.ZERO, null)) {
                                    throw new AssertionError("Changed voxels: " + block.getClass() + " " + state);
                                }
                                if ((block.getFluidState(state).getType() == Fluids.WATER) != waterlogged) {
                                    throw new AssertionError("Changed waterlogging: " + block.getClass() + " " + state);
                                }
                                int slot = StairShapeSlots.index(upper, facing.get2DDataValue(), shape.ordinal());
                                VoxelShape prior = slots.putIfAbsent(slot, actual);
                                if (prior != null && prior != actual) {
                                    throw new AssertionError("Shape reference was not shared for slot " + slot);
                                }
                                cases++;
                            }
                        }
                    }
                }
            }
            if (slots.size() != StairShapeSlots.COUNT) throw new AssertionError("Incomplete shared slots");
            BlockState bottomStraight = blocks.get(0).defaultBlockState()
                    .setValue(StairBlock.SHAPE, StairsShape.STRAIGHT);
            if (blocks.get(0).getShape(bottomStraight, null, BlockPos.ZERO, null)
                    .min(Direction.Axis.Y) >= 0) {
                throw new AssertionError("Bottom stair lost negative-Y overhang");
            }
            VoxelShape outerLeft = blocks.get(0).getShape(
                    bottomStraight.setValue(StairBlock.SHAPE, StairsShape.OUTER_LEFT), null, BlockPos.ZERO, null);
            VoxelShape outerRight = blocks.get(0).getShape(
                    bottomStraight.setValue(StairBlock.SHAPE, StairsShape.OUTER_RIGHT), null, BlockPos.ZERO, null);
            if (!Shapes.joinIsNotEmpty(outerLeft, outerRight, BooleanOp.NOT_SAME)) {
                throw new AssertionError("Outer corners lost handedness");
            }
            System.out.println("ERYDON_SHALLOW_STAIRS_OK: blocks=" + blocks.size() + " states=" + cases
                    + " sharedSlots=" + slots.size()
                    + " enabled=" + Boolean.getBoolean("erydon.perf.shared_stair_shapes"));
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static ShallowStairsBlockBase bottom(Block base) {
        return new ShallowStairsBottomBlock(base.defaultBlockState(), BlockBehaviour.Properties.ofFullCopy(base));
    }

    private static ShallowStairsBlockBase top(Block base) {
        return new ShallowStairsTopBlock(base.defaultBlockState(), BlockBehaviour.Properties.ofFullCopy(base));
    }

    private static void verifySpiralCollisionShapes() throws Exception {
        var block = new StairsSpiralLargeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE));
        var otherMaterial = new StairsSpiralLargeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS));
        int cases = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            String suffix = facing.getClockWise().name();
            for (var part : StairsSpiralLargeBlock.Part.values()) {
                for (boolean cap : new boolean[]{false, true}) {
                    BlockState state = block.defaultBlockState().setValue(StairsSpiralLargeBlock.FACING, facing)
                            .setValue(StairsSpiralLargeBlock.PART, part).setValue(StairsSpiralLargeBlock.CAP, cap);
                    VoxelShape expected = spiralShape((part == StairsSpiralLargeBlock.Part.B
                            ? "BASE_SECTION_" : "COLLISION_" + part.name() + "_") + suffix);
                    if (part == StairsSpiralLargeBlock.Part.B && cap) {
                        expected = Shapes.or(expected, spiralShape("OFFSTEP_SECTION_" + suffix));
                    }
                    VoxelShape actual = block.getCollisionShape(state, null, BlockPos.ZERO, null);
                    if (Shapes.joinIsNotEmpty(expected, actual, BooleanOp.NOT_SAME)) {
                        throw new AssertionError("Spiral collision changed: " + state);
                    }
                    BlockState other = otherMaterial.defaultBlockState().setValue(StairsSpiralLargeBlock.FACING, facing)
                            .setValue(StairsSpiralLargeBlock.PART, part).setValue(StairsSpiralLargeBlock.CAP, cap);
                    VoxelShape selection = state.getShape(null, BlockPos.ZERO, null);
                    for (int repeated = 0; repeated < 10; repeated++) {
                        if (actual != block.getCollisionShape(state, null, BlockPos.ZERO, null)
                                || selection != state.getShape(null, BlockPos.ZERO, null)
                                || selection != state.getInteractionShape(null, BlockPos.ZERO)
                                || selection != otherMaterial.getShape(other, null, BlockPos.ZERO, null)
                                || actual != block.getOcclusionShape(state, null, BlockPos.ZERO)
                                || actual != otherMaterial.getCollisionShape(other, null, BlockPos.ZERO, null)) {
                            throw new AssertionError("Spiral shape was rebuilt instead of shared: " + state);
                        }
                    }
                    cases++;
                }
            }
        }
        System.out.println("ERYDON_SPIRAL_COLLISION_OK: states=" + cases + " cappedSlots=4");
    }

    private static VoxelShape spiralShape(String name) throws Exception {
        var field = StairsSpiralLargeBlock.class.getDeclaredField(name);
        field.setAccessible(true);
        return (VoxelShape) field.get(null);
    }
}
