package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Lighting must never enter a chunk lookup while resolving coping shapes. */
final class CopingLightingLaunchChecks {
    static void run(CopingBlock coping) throws Exception {
        var world = CorniceAssemblyLaunchChecks.world();
        var worker = Executors.newSingleThreadExecutor();
        try {
            int cases = worker.submit(() -> {
                int checked = 0;
                // An unloaded coordinate on a chunk edge exposes neighbour reads.
                var pos = new BlockPos(159999, 80, 159999);
                for (var profile : CopingBlock.Surface.values())
                    for (var facing : Direction.Plane.HORIZONTAL)
                        for (boolean offset : new boolean[]{false, true})
                            for (boolean water : new boolean[]{false, true}) {
                                BlockState state = coping.defaultBlockState().setValue(CopingBlock.SURFACE, profile)
                                        .setValue(CopingBlock.FACING, facing).setValue(CopingBlock.OFFSET, offset)
                                        .setValue(CopingBlock.WATERLOGGED, water);
                                var cached = coping.getShape(state, null, pos, CollisionContext.empty());
                                require(coping.getShape(state, world, pos, CollisionContext.empty()) == cached,
                                        "Lighting outline must use the cached profile");
                                require(coping.getCollisionShape(state, world, pos, CollisionContext.empty()) == cached,
                                        "Lighting collision must use the cached profile");
                                checked++;
                            }
                return checked;
            }).get(5, TimeUnit.SECONDS);
            require(world.reads == 0, "Lighting queried neighbouring chunks");
            for (var profile : CopingBlock.Surface.values()) {
                int before = world.reads;
                coping.getShape(coping.defaultBlockState().setValue(CopingBlock.SURFACE, profile),
                        world, BlockPos.ZERO, CollisionContext.empty());
                if (profile == CopingBlock.Surface.FLAT || profile.aligned())
                    require(world.reads > before, "Server interaction lost dynamic joins");
            }
            System.out.println("ERYDON_COPING_LIGHTING_OK cases=" + cases);
        } finally {
            worker.shutdownNow();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
