package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Exercise the real ServerWorld lighting-thread guard without a save, server or chunk loading. */
final class CorniceLightingLaunchChecks {
    private CorniceLightingLaunchChecks() { }

    static void run() throws Exception {
        var world = CorniceAssemblyLaunchChecks.world();
        var worker = Executors.newSingleThreadExecutor();
        try {
            int cases = worker.submit(() -> {
                int checked = 0;
                BlockPos edge = new BlockPos(159999, 80, 159999);
                for (String style : List.of("modern", "georgian", "byzantine", "gothic")) {
                    CorniceBlock block = cornice(style);
                    for (CorniceBlock.CorniceShape shape : CorniceBlock.CorniceShape.values())
                        for (Direction facing : Direction.Plane.HORIZONTAL) {
                            BlockState state = block.defaultBlockState().setValue(CorniceBlock.SHAPE, shape).setValue(CorniceBlock.FACING, facing);
                            var nativeShape = state.getShape(null, edge, CollisionContext.empty());
                            require(state.getShape(world, edge, CollisionContext.empty()) == nativeShape,
                                    "Lighting outline lost its cached native pose: " + state);
                            require(block.getCollisionShape(state, world, edge, CollisionContext.empty()) == nativeShape,
                                    "Lighting collision entered world-dependent joins: " + state);
                            checked++;
                        }
                }
                return checked;
            }).get(10, TimeUnit.SECONDS);
            require(cases == 288 && world.reads == 0, "Lighting shape resolution queried unloaded chunks or skipped states");
            for (String style : List.of("modern", "georgian", "byzantine", "gothic"))
                for (CorniceBlock.CorniceShape shape : List.of(CorniceBlock.CorniceShape.STRAIGHT, CorniceBlock.CorniceShape.DIAGONAL_PRIMARY)) {
                    int before = world.reads;
                    CorniceBlock block = cornice(style);
                    block.getShape(block.defaultBlockState().setValue(CorniceBlock.SHAPE, shape), world,
                            BlockPos.ZERO, CollisionContext.empty());
                    require(world.reads > before, "Main-thread interaction lost dynamic neighbour joins");
                }
            System.out.println("ERYDON_CORNICE_LIGHTING_OK: 4 profiles x 72 saved poses; off-thread outline/collision use cached native geometry with zero world/chunk reads; main-thread joins remain dynamic");
        } finally {
            worker.shutdownNow();
        }
    }

    private static CorniceBlock cornice(String style) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_" + style));
        require(block instanceof CorniceBlock, "Missing lighting fixture: " + style);
        return (CorniceBlock) block;
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
