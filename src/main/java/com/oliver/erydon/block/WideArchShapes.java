package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.EmptyBlockGetter;

import java.util.Map;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

/** Shapes are derived once from the same authored components as the wide mesh. */
final class WideArchShapes {
    private record Key(Class<?> family, ArchRomanesqueBlock.Arrangement arrangement,
                       int width, Direction facing, boolean reflected, boolean culling) { }
    private static final Map<Key, VoxelShape> CACHE = new ConcurrentHashMap<>();

    private WideArchShapes() { }

    static VoxelShape shape(BlockState state) {
        return shape(state, false);
    }

    static VoxelShape cullingShape(BlockState state) {
        return shape(state, true);
    }

    private static VoxelShape shape(BlockState state, boolean culling) {
        Key key = new Key(state.getBlock().getClass(), state.getValue(ArchRomanesqueBlock.ARRANGEMENT),
                state.getValue(ArchRomanesqueBlock.WIDTH), state.getValue(ArchRomanesqueBlock.FACING),
                ArchRomanesqueBlock.isReflected(state), culling);
        VoxelShape cached = CACHE.get(key);
        if (cached != null) return cached;
        // Resolve dependencies before computeIfAbsent: recursive map updates can share a hash bin.
        VoxelShape previous = key.facing == Direction.NORTH ? null
                : shape(state.setValue(ArchRomanesqueBlock.FACING, key.facing.getCounterClockWise()), culling);
        return CACHE.computeIfAbsent(key, ignored -> create(state, key, previous));
    }

    private static VoxelShape create(BlockState state, Key key, VoxelShape previous) {
        if (previous != null) {
            var boxes = new ArrayList<double[]>();
            previous.forAllBoxes((x0, y0, z0, x1, y1, z1) -> boxes.add(
                    new double[]{1-z1, y0, x0, 1-z0, y1, x1}));
            return AlcoveVoxelShapes.fromBoxes(boxes);
        }
        var boxes = new ArrayList<double[]>();
        for (var component : WideArchLayout.components(key.arrangement)) {
            BlockState source = state.setValue(ArchRomanesqueBlock.ARRANGEMENT, component.arrangement())
                    .setValue(ArchRomanesqueBlock.WIDTH, 3).setValue(ArchRomanesqueBlock.FACING, Direction.NORTH);
            // Transform the exact source geometry before limiting the finished cell's collision.
            VoxelShape shape = key.culling ? ((ArchModernBlock) state.getBlock()).nativeCullingShape(source)
                    : ((com.oliver.erydon.mixin.AuthoredCollisionAccessor) source.getBlock()).erydon$authoredCollision(source, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
                double left = Math.max(0, WideArchLayout.x(x0, component, key.arrangement, key.width));
                double right = Math.min(1, WideArchLayout.x(x1, component, key.arrangement, key.width));
                double bottom = Math.max(0, WideArchLayout.y(y0, component, key.arrangement, key.width));
                double top = Math.min(1, WideArchLayout.y(y1, component, key.arrangement, key.width));
                if (right > left && top > bottom) boxes.add(new double[]{left, bottom, z0, right, top, z1});
            });
        }
        return AlcoveVoxelShapes.fromBoxes(boxes);
    }
}
