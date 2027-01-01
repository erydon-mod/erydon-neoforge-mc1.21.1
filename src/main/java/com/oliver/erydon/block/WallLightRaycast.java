package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;

/** A layer-mounted light can occupy its supporting cell and a touching lateral cell. */
public final class WallLightRaycast {
    private WallLightRaycast() { }

    public static BlockHitResult closest(BlockGetter world, Vec3 start, Vec3 end, BlockPos cell,
                                          BlockState cellState, BlockHitResult original) {
        if (cellState.getBlock() instanceof WallLightBlock && original != null
                && original.getBlockPos().equals(cell) && !contains(cell, original.getLocation())) original = null;
        BlockHitResult best = original;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && z == 0) continue;
            BlockPos owner = cell.offset(x, 0, z);
            BlockState state = world.getBlockState(owner);
            if (!(state.getBlock() instanceof WallLightBlock)
                    || WallLightSupport.offset(world, owner, state) == WallLightMount.NONE) continue;
            var hit = state.getShape(world, owner, CollisionContext.empty()).clip(start, end, owner);
            // Do not let a translated outline bypass an opaque DDA cell in front of it.
            if (hit != null && contains(cell, hit.getLocation()) && (best == null
                    || hit.getLocation().distanceToSqr(start) < best.getLocation().distanceToSqr(start))) best = hit;
        }
        return best;
    }

    private static boolean contains(BlockPos cell, Vec3 point) {
        double epsilon = 1.0e-7;
        return point.x >= cell.getX() - epsilon && point.x <= cell.getX() + 1 + epsilon
                && point.y >= cell.getY() - epsilon && point.y <= cell.getY() + 1 + epsilon
                && point.z >= cell.getZ() - epsilon && point.z <= cell.getZ() + 1 + epsilon;
    }
}
